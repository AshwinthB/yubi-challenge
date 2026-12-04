package com.yubi.bondengine.unit;

import com.yubi.bondengine.app.BatchCliArguments;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BatchCliArgumentsTest {
    @Test
    void priceCommandMapsModeAndWorkersToBatchProperties() {
        assertArrayEquals(
                new String[] {
                        "--bond-engine.batch.mode=PARALLEL",
                        "--bond-engine.batch.workers=8",
                        "--bond-engine.input.bonds=data/custom.csv"
                },
                BatchCliArguments.normalize(new String[] {
                        "price",
                        "--mode",
                        "parallel",
                        "--workers=8",
                        "--bond-engine.input.bonds=data/custom.csv"
                }));
    }

    @Test
    void priceCommandRejectsInvalidModesAndWorkerCounts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> BatchCliArguments.normalize(new String[] {"price", "--mode", "BATCH"}));
        assertThrows(
                IllegalArgumentException.class,
                () -> BatchCliArguments.normalize(new String[] {"price", "--workers", "0"}));
    }
}
