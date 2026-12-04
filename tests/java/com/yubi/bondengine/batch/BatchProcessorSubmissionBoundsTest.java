package com.yubi.bondengine.batch;

import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.validation.ValidationService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatchProcessorSubmissionBoundsTest {
    @Test
    void parallelSubmissionNeverExceedsTwiceTheWorkerCount() throws Exception {
        int workers = 2;
        int maximumInFlight = workers * 2;
        TrackingExecutor executor = new TrackingExecutor(workers);
        List<BondCsvRecord> input = new SyntheticBondGenerator().generate(
                40, KernelType.REFERENCE, new ValidationService());
        BatchProcessor processor = new BatchProcessor(
                new BatchProcessingConfig(BatchProcessingMode.PARALLEL, workers, 1),
                ignored -> executor);
        CountDownLatch workersEntered = new CountDownLatch(workers);
        CountDownLatch releaseWorkers = new CountDownLatch(1);
        ExecutorService caller = Executors.newSingleThreadExecutor();

        try {
            Future<List<PricingOutputRow>> result = caller.submit(() -> processor.process(
                    input,
                    KernelType.REFERENCE,
                    "TEST-SNAPSHOT",
                    record -> {
                        workersEntered.countDown();
                        try {
                            if (!releaseWorkers.await(5, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("Timed out waiting to release worker");
                            }
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException("Worker was interrupted", exception);
                        }
                        return PricingOutputRow.failed(
                                record, KernelType.REFERENCE, "TEST-SNAPSHOT", "TEST", "done");
                    }));

            assertTrue(workersEntered.await(5, TimeUnit.SECONDS));
            assertTrue(executor.awaitSubmitted(maximumInFlight, 5, TimeUnit.SECONDS));
            assertEquals(maximumInFlight, executor.totalSubmitted());
            releaseWorkers.countDown();
            assertEquals(input.size(), result.get(10, TimeUnit.SECONDS).size());
            assertEquals(input.size(), executor.totalSubmitted());
        } finally {
            releaseWorkers.countDown();
            caller.shutdownNow();
            executor.shutdownNow();
        }
    }

    private static final class TrackingExecutor extends AbstractExecutorService {
        private final ExecutorService delegate;
        private final AtomicInteger submitted = new AtomicInteger();

        private TrackingExecutor(int workers) {
            delegate = Executors.newFixedThreadPool(workers);
        }

        @Override
        public void execute(Runnable command) {
            submitted.incrementAndGet();
            try {
                delegate.execute(command);
            } catch (RuntimeException exception) {
                submitted.decrementAndGet();
                throw exception;
            }
        }

        private int totalSubmitted() {
            return submitted.get();
        }

        private boolean awaitSubmitted(int expected, long timeout, TimeUnit unit)
                throws InterruptedException {
            long deadline = System.nanoTime() + unit.toNanos(timeout);
            while (System.nanoTime() < deadline) {
                if (totalSubmitted() >= expected) {
                    return true;
                }
                Thread.sleep(1);
            }
            return totalSubmitted() >= expected;
        }

        @Override
        public void shutdown() {
            delegate.shutdown();
        }

        @Override
        public List<Runnable> shutdownNow() {
            return delegate.shutdownNow();
        }

        @Override
        public boolean isShutdown() {
            return delegate.isShutdown();
        }

        @Override
        public boolean isTerminated() {
            return delegate.isTerminated();
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit)
                throws InterruptedException {
            return delegate.awaitTermination(timeout, unit);
        }
    }
}
