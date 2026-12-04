package com.yubi.bondengine.integration;

import com.yubi.bondengine.app.BatchExecutionService;
import com.yubi.bondengine.app.BatchFatalException;
import com.yubi.bondengine.app.BatchRunner;
import com.yubi.bondengine.app.BondEngineApplication;
import com.yubi.bondengine.batch.BatchRunConfig;
import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.config.EngineProperties;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvFormatException;
import com.yubi.bondengine.io.CsvTable;
import com.yubi.bondengine.io.PricingResultsCsvWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
        classes = BondEngineApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "bond-engine.mode=server")
class BatchExecutionTest {
    @Autowired
    private BatchExecutionService batchExecutionService;

    @Autowired
    private BatchRunConfig defaultConfig;

    @Autowired
    private EngineProperties engineProperties;

    @Test
    void sampleRunReturnsTwelveRowsAndFourExpectedValidationFailures(@TempDir Path temp)
            throws Exception {
        var result = batchExecutionService.execute(config(temp.resolve("output"), KernelType.REFERENCE));

        assertEquals(12, result.summary().total());
        assertEquals(8, result.summary().succeeded());
        assertEquals(4, result.summary().failed());
        assertEquals(4, result.summary().failuresByErrorCode().values().stream()
                .mapToInt(Integer::intValue).sum());

        CsvTable table = read(result.pricingResults());
        assertEquals(12, table.records().size());
        assertEquals(List.of(
                        "INVALID_COUPON_RATE",
                        "INVALID_FREQUENCY",
                        "INVALID_CURRENCY",
                        "SETTLEMENT_BEFORE_ISSUE"),
                table.records().subList(8, 12).stream()
                        .map(row -> row.fields().get(PricingResultsCsvWriter.HEADERS
                                .indexOf("error_code")))
                        .toList());
        assertTrue(Files.exists(result.elasticityResults()));
        assertTrue(Files.exists(result.runSummary()));
        assertEquals(engineProperties.toMarketDataConfig().snapshotId(),
                table.records().get(0).fields().get(
                        PricingResultsCsvWriter.HEADERS.indexOf("market_snapshot_id")));
    }

    @Test
    void pricingCsvIsByteIdenticalAcrossRuns(@TempDir Path temp) throws Exception {
        var first = batchExecutionService.execute(
                config(temp.resolve("first"), KernelType.REFERENCE));
        var second = batchExecutionService.execute(
                config(temp.resolve("second"), KernelType.REFERENCE));

        assertArrayEquals(
                Files.readAllBytes(first.pricingResults()),
                Files.readAllBytes(second.pricingResults()));
    }

    @Test
    void referenceAndOptimizedPricingStayWithinTolerance(@TempDir Path temp) throws Exception {
        var reference = batchExecutionService.execute(
                config(temp.resolve("reference"), KernelType.REFERENCE));
        var optimized = batchExecutionService.execute(
                config(temp.resolve("optimized"), KernelType.OPTIMIZED));
        CsvTable referenceRows = read(reference.pricingResults());
        CsvTable optimizedRows = read(optimized.pricingResults());
        int statusColumn = PricingResultsCsvWriter.HEADERS.indexOf("status");
        int cleanColumn = PricingResultsCsvWriter.HEADERS.indexOf("clean_price_per_100");
        int dirtyColumn = PricingResultsCsvWriter.HEADERS.indexOf("dirty_price_per_100");

        for (int index = 0; index < referenceRows.records().size(); index++) {
            var referenceRow = referenceRows.records().get(index).fields();
            var optimizedRow = optimizedRows.records().get(index).fields();
            if (!"SUCCESS".equals(referenceRow.get(statusColumn))) {
                continue;
            }
            assertTrue(new BigDecimal(referenceRow.get(cleanColumn))
                    .subtract(new BigDecimal(optimizedRow.get(cleanColumn))).abs()
                    .compareTo(new BigDecimal("1e-8")) <= 0);
            assertTrue(new BigDecimal(referenceRow.get(dirtyColumn))
                    .subtract(new BigDecimal(optimizedRow.get(dirtyColumn))).abs()
                    .compareTo(new BigDecimal("1e-8")) <= 0);
        }
    }

    @Test
    void batchRunnerReturnsZeroEvenWhenInputContainsFailedRecords(@TempDir Path temp) {
        BatchRunConfig config = config(temp.resolve("runner"), KernelType.REFERENCE);
        BatchRunner runner = new BatchRunner(
                new EngineConfig(ExecutionMode.BATCH, 2), config, batchExecutionService);

        runner.run(new DefaultApplicationArguments(new String[0]));

        assertEquals(0, runner.getExitCode());
    }

    @Test
    void missingInputIsMappedToFatalExitCodeTwo(@TempDir Path temp) {
        BatchRunConfig missing = new BatchRunConfig(
                temp.resolve("missing.csv"),
                defaultConfig.marketInput(),
                defaultConfig.demandInput(),
                temp.resolve("missing-output"),
                KernelType.REFERENCE,
                defaultConfig.candidateYields(),
                defaultConfig.elasticityTargetBondId(),
                defaultConfig.engineVersion());
        BatchRunner runner = new BatchRunner(
                new EngineConfig(ExecutionMode.BATCH, 2), missing, batchExecutionService);

        runner.run(new DefaultApplicationArguments(new String[0]));

        assertEquals(2, runner.getExitCode());
    }

    @Test
    void bondFileMissingRequiredHeaderUsesFatalExitCodeTwo(@TempDir Path temp) throws Exception {
        Path deficientInput = temp.resolve("header-deficient.csv");
        Files.writeString(deficientInput, "bond_id\n");
        BatchRunConfig deficient = new BatchRunConfig(
                deficientInput,
                defaultConfig.marketInput(),
                defaultConfig.demandInput(),
                temp.resolve("header-deficient-output"),
                KernelType.REFERENCE,
                defaultConfig.candidateYields(),
                defaultConfig.elasticityTargetBondId(),
                defaultConfig.engineVersion());

        BatchFatalException exception = assertThrows(
                BatchFatalException.class, () -> batchExecutionService.execute(deficient));
        assertTrue(exception.getCause() instanceof CsvFormatException);
        assertTrue(exception.getMessage().contains("missing required header: currency"));

        BatchRunner runner = new BatchRunner(
                new EngineConfig(ExecutionMode.BATCH, 2), deficient, batchExecutionService);
        runner.run(new DefaultApplicationArguments(new String[0]));
        assertEquals(2, runner.getExitCode());
    }

    private BatchRunConfig config(Path output, KernelType kernel) {
        return new BatchRunConfig(
                defaultConfig.bondsInput(),
                defaultConfig.marketInput(),
                defaultConfig.demandInput(),
                output,
                kernel,
                defaultConfig.candidateYields(),
                defaultConfig.elasticityTargetBondId(),
                defaultConfig.engineVersion());
    }

    private static CsvTable read(Path path) throws Exception {
        try (var reader = Files.newBufferedReader(path)) {
            return new CsvReader().read(reader, PricingResultsCsvWriter.HEADERS);
        }
    }
}
