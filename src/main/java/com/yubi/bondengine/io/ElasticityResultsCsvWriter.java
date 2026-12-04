package com.yubi.bondengine.io;

import com.yubi.bondengine.elasticity.DemandPipelineResult;
import com.yubi.bondengine.elasticity.LogLogOlsResult;

import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class ElasticityResultsCsvWriter {
    private static final List<String> HEADERS = List.of(
            "alpha",
            "beta",
            "n",
            "r_squared",
            "data_type",
            "yield",
            "clean_price",
            "expected_quantity",
            "expected_proceeds");

    private final CsvWriter csvWriter;

    public ElasticityResultsCsvWriter() {
        this(new CsvWriter());
    }

    public ElasticityResultsCsvWriter(CsvWriter csvWriter) {
        this.csvWriter = csvWriter;
    }

    public byte[] write(
            LogLogOlsResult model, String dataType, List<DemandPipelineResult> pipelineResults)
            throws IOException {
        StringWriter output = new StringWriter();
        List<List<String>> rows = pipelineResults.stream()
                .map(result -> List.of(
                        Double.toString(model.alpha()),
                        Double.toString(model.beta()),
                        Integer.toString(model.n()),
                        Double.toString(model.rSquared()),
                        dataType,
                        value(result.candidateYield()),
                        value(result.cleanPricePer100()),
                        value(result.expectedQuantity()),
                        value(result.expectedProceeds())))
                .toList();
        csvWriter.write(output, HEADERS, rows);
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String value(BigDecimal value) {
        return value.toPlainString();
    }
}
