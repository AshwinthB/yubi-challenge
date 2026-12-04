package com.yubi.bondengine.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yubi.bondengine.batch.BatchPricingResult;
import com.yubi.bondengine.batch.BatchRunConfig;
import com.yubi.bondengine.batch.PricingBatchProcessor;
import com.yubi.bondengine.batch.PricingOutputRow;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.domain.ValidationResult;
import com.yubi.bondengine.elasticity.ElasticityRegressionStatus;
import com.yubi.bondengine.elasticity.LogLogOls;
import com.yubi.bondengine.elasticity.LogLogOlsResult;
import com.yubi.bondengine.domain.DemandObservation;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.io.DemandCsvData;
import com.yubi.bondengine.io.DemandObservationCsvParser;
import com.yubi.bondengine.io.ElasticityResultsCsvWriter;
import com.yubi.bondengine.io.PricingResultsCsvWriter;
import com.yubi.bondengine.marketdata.MarketDataCsvParser;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import com.yubi.bondengine.validation.ValidationService;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

public final class BatchExecutionService {
    private final BatchRunConfig defaultConfig;
    private final MarketDataSnapshot configuredMarketSnapshot;
    private final PricingBatchProcessor pricingBatchProcessor;
    private final PricingEngineFacade pricingEngine;
    private final ValidationService validationService;
    private final ObjectMapper objectMapper;

    public BatchExecutionService(
            BatchRunConfig defaultConfig,
            MarketDataSnapshot configuredMarketSnapshot,
            PricingBatchProcessor pricingBatchProcessor,
            PricingEngineFacade pricingEngine,
            ValidationService validationService,
            ObjectMapper objectMapper) {
        this.defaultConfig = defaultConfig;
        this.configuredMarketSnapshot = configuredMarketSnapshot;
        this.pricingBatchProcessor = pricingBatchProcessor;
        this.pricingEngine = pricingEngine;
        this.validationService = validationService;
        this.objectMapper = objectMapper;
    }

    public BatchRunResult execute() {
        return execute(defaultConfig);
    }

    public BatchRunResult execute(BatchRunConfig config) {
        long startNanos = System.nanoTime();
        requireReadable(config.bondsInput(), "bond input");
        requireReadable(config.marketInput(), "market input");
        requireReadable(config.demandInput(), "demand input");

        try {
            BatchPricingResult pricing;
            try (Reader reader = Files.newBufferedReader(config.bondsInput())) {
                pricing = pricingBatchProcessor.process(reader, config.kernel());
            }

            DemandCsvData demandData;
            try (Reader reader = Files.newBufferedReader(config.demandInput())) {
                demandData = new DemandObservationCsvParser().parse(reader);
            }
            LogLogOlsResult model = new LogLogOls().fit(demandData.observations());
            if (model.status() != ElasticityRegressionStatus.SUCCESS) {
                throw new BatchFatalException(
                        "Demand regression failed: " + model.status());
            }

            BondCsvRecord target = findTarget(pricing.inputRecords(), config.elasticityTargetBondId());
            if (!target.valid()) {
                throw new BatchFatalException(
                        "Configured elasticity target bond is invalid: "
                                + config.elasticityTargetBondId());
            }
            ValidationResult targetValidation = validationService.validateBondAndSettlement(
                    target.bond(),
                    target.pricingRequest().settlementDate(),
                    config.kernel());
            requireValidTarget(targetValidation);

            List<com.yubi.bondengine.elasticity.DemandPipelineResult> pipelineResults =
                    evaluateCandidates(
                            target.bond(),
                            target.pricingRequest().settlementDate(),
                            config.kernel(),
                            config.candidateYields(),
                            model,
                            configuredMarketSnapshot.snapshotId());

            byte[] pricingBytes = new PricingResultsCsvWriter().write(pricing.outputRows());
            byte[] elasticityBytes = new ElasticityResultsCsvWriter().write(
                    model, demandData.dataType(), pipelineResults);

            Files.createDirectories(config.outputDirectory());
            Path pricingPath = config.outputDirectory().resolve("pricing_results.csv");
            Path elasticityPath = config.outputDirectory().resolve("elasticity_results.csv");
            Path summaryPath = config.outputDirectory().resolve("run_summary.json");
            Files.write(pricingPath, pricingBytes);
            Files.write(elasticityPath, elasticityBytes);

            BatchRunSummary summary = summarize(
                    pricing.outputRows(),
                    config.kernel(),
                    configuredMarketSnapshot.snapshotId(),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos),
                    config.engineVersion());
            byte[] summaryBytes = objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsBytes(summary);
            byte[] withNewline = java.util.Arrays.copyOf(summaryBytes, summaryBytes.length + 1);
            withNewline[withNewline.length - 1] = '\n';
            Files.write(summaryPath, withNewline);
            return new BatchRunResult(summary, pricingPath, elasticityPath, summaryPath);
        } catch (BatchFatalException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new BatchFatalException("Unable to read or write batch files: "
                    + exception.getMessage(), exception);
        } catch (IllegalArgumentException exception) {
            throw new BatchFatalException("Invalid batch input or configuration: "
                    + exception.getMessage(), exception);
        }
    }

    private List<com.yubi.bondengine.elasticity.DemandPipelineResult> evaluateCandidates(
            Bond bond,
            java.time.LocalDate settlementDate,
            KernelType kernel,
            List<java.math.BigDecimal> candidates,
            LogLogOlsResult model,
            String snapshotId) {
        List<com.yubi.bondengine.elasticity.DemandPipelineResult> results =
                new ArrayList<>(candidates.size());
        for (java.math.BigDecimal candidate : candidates) {
            PricingRequest request = new PricingRequest(
                    bond, settlementDate, candidate, null, kernel);
            requireValidTarget(validationService.validate(request));
            results.add(pricingEngine.evaluateDemand(
                    bond, settlementDate, candidate, kernel, model, snapshotId));
        }
        return List.copyOf(results);
    }

    private static BondCsvRecord findTarget(List<BondCsvRecord> records, String targetBondId) {
        return records.stream()
                .filter(record -> targetBondId.equals(record.bond().bondId()))
                .findFirst()
                .orElseThrow(() -> new BatchFatalException(
                        "Elasticity target bond not found: " + targetBondId));
    }

    private static void requireValidTarget(ValidationResult validation) {
        if (validation.valid()) {
            return;
        }
        ValidationError first = validation.errors().get(0);
        throw new BatchFatalException(
                "Invalid elasticity target or candidate: " + first.code() + ": " + first.message());
    }

    private static void requireReadable(Path path, String description) {
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new BatchFatalException(
                    "Missing or unreadable " + description + " file: " + path);
        }
    }

    private static BatchRunSummary summarize(
            List<PricingOutputRow> rows,
            KernelType kernel,
            String snapshotId,
            long elapsedMs,
            String engineVersion) {
        int succeeded = 0;
        Map<String, Integer> failures = new TreeMap<>();
        for (PricingOutputRow row : rows) {
            if ("SUCCESS".equals(row.status())) {
                succeeded++;
            } else {
                failures.merge(row.errorCode() == null ? "UNKNOWN" : row.errorCode(), 1, Integer::sum);
            }
        }
        return new BatchRunSummary(
                rows.size(),
                succeeded,
                rows.size() - succeeded,
                failures,
                kernel,
                snapshotId,
                elapsedMs,
                engineVersion);
    }
}
