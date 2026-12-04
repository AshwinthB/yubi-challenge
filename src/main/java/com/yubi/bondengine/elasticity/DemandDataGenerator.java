package com.yubi.bondengine.elasticity;

import com.yubi.bondengine.domain.DemandObservation;
import com.yubi.bondengine.io.CsvWriter;

import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/**
 * Creates deterministic synthetic demand observations, not valuation inputs.
 */
public final class DemandDataGenerator {
    public static final long SEED = 20261204L;
    public static final double PRICE_MINIMUM = 94.0;
    public static final double PRICE_MAXIMUM = 106.0;
    private static final double NOISE_STANDARD_DEVIATION = 0.02;
    private static final List<String> HEADERS = List.of(
            "issue_id",
            "price_per_100",
            "yield",
            "quantity",
            "observation_id",
            "data_type");

    private final CsvWriter csvWriter;

    public DemandDataGenerator() {
        this(new CsvWriter());
    }

    public DemandDataGenerator(CsvWriter csvWriter) {
        this.csvWriter = Objects.requireNonNull(csvWriter, "csvWriter must not be null");
    }

    public List<DemandObservation> generate(int count, double alpha, double beta) {
        if (count < 0) {
            throw new IllegalArgumentException("count must not be negative");
        }
        if (!Double.isFinite(alpha) || !Double.isFinite(beta)) {
            throw new IllegalArgumentException("alpha and beta must be finite");
        }
        Random random = new Random(SEED);
        List<DemandObservation> observations = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            double priceValue = PRICE_MINIMUM
                    + random.nextDouble() * (PRICE_MAXIMUM - PRICE_MINIMUM);
            double logQuantity = alpha + beta * StrictMath.log(priceValue)
                    + random.nextGaussian() * NOISE_STANDARD_DEVIATION;
            double quantityValue = StrictMath.exp(logQuantity);
            if (!(quantityValue > 0.0) || !Double.isFinite(quantityValue)) {
                throw new IllegalArgumentException(
                        "Generated quantity is not finite and positive for observation " + index);
            }
            observations.add(new DemandObservation(
                    String.format("SYNTHETIC-ISSUE-%04d", index + 1),
                    BigDecimal.valueOf(priceValue),
                    null,
                    BigDecimal.valueOf(quantityValue),
                    String.format("SYNTHETIC-OBS-%04d", index + 1)));
        }
        return List.copyOf(observations);
    }

    public void writeCsv(Path path, int count, double alpha, double beta) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        List<List<String>> rows = new ArrayList<>();
        for (DemandObservation observation : generate(count, alpha, beta)) {
            rows.add(List.of(
                    observation.issueId(),
                    observation.pricePer100().toPlainString(),
                    "",
                    observation.quantity().toString(),
                    observation.observationId(),
                    "SYNTHETIC"));
        }
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (BufferedWriter writer = Files.newBufferedWriter(
                path,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE)) {
            csvWriter.write(writer, HEADERS, rows);
        }
    }
}
