package com.yubi.bondengine.app;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.batch.BatchRunConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bond-engine.mode", havingValue = "batch", matchIfMissing = true)
public class BatchRunner implements ApplicationRunner, ExitCodeGenerator {
    private static final Logger LOGGER = LoggerFactory.getLogger(BatchRunner.class);

    private final EngineConfig engineConfig;
    private final BatchRunConfig batchRunConfig;
    private final BatchExecutionService batchExecutionService;
    private int exitCode;

    public BatchRunner(
            EngineConfig engineConfig,
            BatchRunConfig batchRunConfig,
            BatchExecutionService batchExecutionService) {
        this.engineConfig = engineConfig;
        this.batchRunConfig = batchRunConfig;
        this.batchExecutionService = batchExecutionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (isBenchmarkCommand(args)) {
            return;
        }
        if (engineConfig.mode() == ExecutionMode.BATCH) {
            try {
                BatchRunResult result = batchExecutionService.execute(batchRunConfig);
                var summary = result.summary();
                System.out.printf(
                        "Batch completed: total=%d succeeded=%d failed=%d kernel=%s snapshot=%s%n",
                        summary.total(),
                        summary.succeeded(),
                        summary.failed(),
                        summary.kernel(),
                        summary.snapshotId());
                System.out.printf(
                        "Failures by error code: %s%nPricing CSV: %s%nElasticity CSV: %s%n"
                                + "Run summary: %s%n",
                        summary.failuresByErrorCode(),
                        result.pricingResults(),
                        result.elasticityResults(),
                        result.runSummary());
                LOGGER.info("Yubi Bond Engine batch completed");
            } catch (BatchFatalException exception) {
                exitCode = 2;
                System.err.println("Fatal batch error: " + exception.getMessage());
            } catch (RuntimeException exception) {
                exitCode = 1;
                System.err.println("Unexpected batch error: " + exception.getMessage());
            }
        }
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    private static boolean isBenchmarkCommand(ApplicationArguments args) {
        String[] sourceArguments = args.getSourceArgs();
        return sourceArguments.length > 0
                && "benchmark".equalsIgnoreCase(sourceArguments[0]);
    }
}
