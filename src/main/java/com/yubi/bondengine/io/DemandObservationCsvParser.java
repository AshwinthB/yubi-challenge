package com.yubi.bondengine.io;

import com.yubi.bondengine.domain.DemandObservation;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class DemandObservationCsvParser {
    public static final List<String> REQUIRED_HEADERS = List.of(
            "issue_id",
            "price_per_100",
            "yield",
            "quantity",
            "observation_id",
            "data_type");

    private final CsvReader csvReader;

    public DemandObservationCsvParser() {
        this(new CsvReader());
    }

    public DemandObservationCsvParser(CsvReader csvReader) {
        this.csvReader = csvReader;
    }

    public DemandCsvData parse(Reader reader) throws IOException {
        CsvTable table = csvReader.read(reader, REQUIRED_HEADERS);
        int issueIndex = table.headers().indexOf("issue_id");
        int priceIndex = table.headers().indexOf("price_per_100");
        int yieldIndex = table.headers().indexOf("yield");
        int quantityIndex = table.headers().indexOf("quantity");
        int observationIndex = table.headers().indexOf("observation_id");
        int dataTypeIndex = table.headers().indexOf("data_type");
        List<DemandObservation> observations = new ArrayList<>(table.records().size());
        Set<String> dataTypes = new HashSet<>();

        for (CsvRecord row : table.records()) {
            String dataType = required(row, dataTypeIndex, "data_type");
            dataTypes.add(dataType);
            observations.add(new DemandObservation(
                    required(row, issueIndex, "issue_id"),
                    decimal(row, priceIndex, "price_per_100", true),
                    decimal(row, yieldIndex, "yield", false),
                    decimal(row, quantityIndex, "quantity", true),
                    required(row, observationIndex, "observation_id")));
        }
        String dataType = dataTypes.size() == 1
                ? dataTypes.iterator().next()
                : dataTypes.isEmpty() ? "" : "MIXED";
        return new DemandCsvData(observations, dataType);
    }

    private static BigDecimal decimal(
            CsvRecord row, int index, String field, boolean required) throws IOException {
        String value = row.fields().get(index);
        if (value.isBlank()) {
            if (!required) {
                return null;
            }
            throw new CsvFormatException(
                    row.lineNumber(), field + " must not be blank");
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new CsvFormatException(
                    row.lineNumber(), "Invalid decimal in " + field + ": " + value, exception);
        }
    }

    private static String required(CsvRecord row, int index, String field) throws IOException {
        String value = row.fields().get(index);
        if (value.isBlank()) {
            throw new CsvFormatException(row.lineNumber(), field + " must not be blank");
        }
        return value;
    }
}
