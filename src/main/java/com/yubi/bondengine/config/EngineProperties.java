package com.yubi.bondengine.config;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.batch.BatchRunConfig;
import com.yubi.bondengine.batch.BatchProcessingConfig;
import com.yubi.bondengine.batch.BatchProcessingMode;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.marketdata.MarketDataConfig;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Instant;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "bond-engine")
public record EngineProperties(
        @DefaultValue("batch") ExecutionMode mode,
        @DefaultValue Zero zero,
        @DefaultValue Valuation valuation,
        @DefaultValue Market market,
        @DefaultValue Input input,
        @DefaultValue Output output,
        @DefaultValue Batch batch,
        @DefaultValue("REFERENCE") KernelType kernel,
        @DefaultValue Elasticity elasticity,
        @DefaultValue("0.0.1-SNAPSHOT") String engineVersion) {
    public EngineProperties {
        if (mode == null) {
            throw new IllegalArgumentException("bond-engine.mode must not be null");
        }
        if (zero == null) {
            throw new IllegalArgumentException("bond-engine.zero must not be null");
        }
        if (valuation == null) {
            throw new IllegalArgumentException("bond-engine.valuation must not be null");
        }
        if (market == null) {
            throw new IllegalArgumentException("bond-engine.market must not be null");
        }
        if (input == null || output == null || batch == null || kernel == null || elasticity == null) {
            throw new IllegalArgumentException("Batch and elasticity configuration must not be null");
        }
        if (engineVersion == null || engineVersion.isBlank()) {
            throw new IllegalArgumentException("bond-engine.engine.version must not be blank");
        }
    }

    public EngineConfig toCoreConfig() {
        return new EngineConfig(mode, zero.compounding().frequency());
    }

    public MarketDataConfig toMarketDataConfig() {
        return new MarketDataConfig(
                valuation.timestamp(), market.max().age().hours(), market.snapshot().id());
    }

    public BatchRunConfig toBatchRunConfig() {
        return new BatchRunConfig(
                Path.of(input.bonds()),
                Path.of(input.market()),
                Path.of(input.demand()),
                Path.of(output.dir()),
                kernel,
                elasticity.candidateYields(),
                elasticity.targetBondId(),
                engineVersion);
    }

    public BatchProcessingConfig toBatchProcessingConfig() {
        return batch.toConfig();
    }

    public record Batch(
            @DefaultValue("SEQUENTIAL") BatchProcessingMode mode,
            @DefaultValue("0") int workers,
            @DefaultValue("1000") int chunkSize) {
        public Batch {
            if (mode == null) {
                throw new IllegalArgumentException("bond-engine.batch.mode must not be null");
            }
            if (workers < 0) {
                throw new IllegalArgumentException(
                        "bond-engine.batch.workers must not be negative");
            }
            if (workers == 0) {
                workers = Runtime.getRuntime().availableProcessors();
            }
            if (chunkSize < 1) {
                throw new IllegalArgumentException(
                        "bond-engine.batch.chunk.size must be at least 1");
            }
        }

        public BatchProcessingConfig toConfig() {
            return new BatchProcessingConfig(mode, workers, chunkSize);
        }
    }

    public record Zero(@DefaultValue Compounding compounding) {
        public Zero {
            if (compounding == null) {
                throw new IllegalArgumentException(
                        "bond-engine.zero.compounding must not be null");
            }
        }
    }

    public record Compounding(@DefaultValue("2") int frequency) {
        public Compounding {
            if (frequency != 1 && frequency != 2 && frequency != 4) {
                throw new IllegalArgumentException(
                        "bond-engine.zero.compounding.frequency must be 1, 2, or 4");
            }
        }
    }

    public record Valuation(Instant timestamp) {
        public Valuation {
            if (timestamp == null) {
                throw new IllegalArgumentException(
                        "bond-engine.valuation.timestamp must not be null");
            }
        }
    }

    public record Market(
            @DefaultValue Max max,
            @DefaultValue Snapshot snapshot) {
        public Market {
            if (max == null || snapshot == null) {
                throw new IllegalArgumentException("bond-engine.market settings must not be null");
            }
        }
    }

    public record Max(@DefaultValue Age age) {
        public Max {
            if (age == null) {
                throw new IllegalArgumentException("bond-engine.market.max.age must not be null");
            }
        }
    }

    public record Age(@DefaultValue("24") long hours) {
        public Age {
            if (hours < 0) {
                throw new IllegalArgumentException(
                        "bond-engine.market.max.age.hours must not be negative");
            }
        }
    }

    public record Snapshot(String id) {
        public Snapshot {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException(
                        "bond-engine.market.snapshot.id must not be blank");
            }
        }
    }

    public record Input(
            @DefaultValue("data/sample_bonds.csv") String bonds,
            @DefaultValue("data/market_data.csv") String market,
            @DefaultValue("data/demand_observations.csv") String demand) {
        public Input {
            requirePath(bonds, "bond-engine.input.bonds");
            requirePath(market, "bond-engine.input.market");
            requirePath(demand, "bond-engine.input.demand");
        }
    }

    public record Output(@DefaultValue("output") String dir) {
        public Output {
            requirePath(dir, "bond-engine.output.dir");
        }
    }

    public record Elasticity(
            @DefaultValue("0.04,0.06,0.08") List<BigDecimal> candidateYields,
            @DefaultValue("BOND-001") String targetBondId) {
        public Elasticity {
            candidateYields = List.copyOf(candidateYields);
            if (candidateYields.isEmpty()) {
                throw new IllegalArgumentException(
                        "bond-engine.elasticity.candidate-yields must not be empty");
            }
            for (BigDecimal candidateYield : candidateYields) {
                if (candidateYield == null
                        || candidateYield.compareTo(new BigDecimal("-0.5")) < 0
                        || candidateYield.compareTo(BigDecimal.ONE) > 0) {
                    throw new IllegalArgumentException(
                            "bond-engine.elasticity.candidate-yields must be in [-0.5, 1.0]");
                }
            }
            if (targetBondId == null || targetBondId.isBlank()) {
                throw new IllegalArgumentException(
                        "bond-engine.elasticity.target-bond-id must not be blank");
            }
        }
    }

    private static void requirePath(String value, String property) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(property + " must not be blank");
        }
    }
}
