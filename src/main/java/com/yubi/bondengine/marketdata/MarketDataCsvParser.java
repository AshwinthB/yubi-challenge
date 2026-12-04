package com.yubi.bondengine.marketdata;

import com.yubi.bondengine.domain.MarketQuote;
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvRecord;
import com.yubi.bondengine.io.CsvTable;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class MarketDataCsvParser {
    public static final List<String> REQUIRED_HEADERS = List.of(
            "bond_id",
            "clean_price_per_100",
            "yield",
            "timestamp",
            "source_id",
            "currency");

    private final CsvReader csvReader;

    public MarketDataCsvParser() {
        this(new CsvReader());
    }

    public MarketDataCsvParser(CsvReader csvReader) {
        this.csvReader = Objects.requireNonNull(csvReader, "csvReader must not be null");
    }

    public List<MarketQuote> parse(Reader input) throws IOException {
        CsvTable table = csvReader.read(input, REQUIRED_HEADERS);
        Map<String, Integer> indexes = new HashMap<>();
        for (int index = 0; index < table.headers().size(); index++) {
            indexes.put(table.headers().get(index), index);
        }

        List<MarketQuote> quotes = new ArrayList<>(table.records().size());
        for (CsvRecord row : table.records()) {
            quotes.add(parseRow(row, indexes));
        }
        return List.copyOf(quotes);
    }

    private static MarketQuote parseRow(CsvRecord row, Map<String, Integer> indexes) {
        String bondId = field(row, indexes, "bond_id");
        if (bondId == null || bondId.isBlank()) {
            throw new MarketDataFormatException(
                    row.lineNumber(), "bond_id must not be blank", null);
        }
        BigDecimal cleanPrice = decimal(row, indexes, "clean_price_per_100");
        BigDecimal yield = decimal(row, indexes, "yield");
        Instant timestamp = instant(row, indexes);
        return new MarketQuote(
                bondId,
                cleanPrice,
                yield,
                timestamp,
                field(row, indexes, "source_id"),
                field(row, indexes, "currency"));
    }

    private static BigDecimal decimal(
            CsvRecord row, Map<String, Integer> indexes, String name) {
        String value = field(row, indexes, name);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new MarketDataFormatException(
                    row.lineNumber(), "Invalid decimal in " + name + ": " + value, exception);
        }
    }

    private static Instant instant(CsvRecord row, Map<String, Integer> indexes) {
        String value = field(row, indexes, "timestamp");
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException exception) {
            throw new MarketDataFormatException(
                    row.lineNumber(), "timestamp must be ISO-8601 UTC: " + value, exception);
        }
    }

    private static String field(
            CsvRecord row, Map<String, Integer> indexes, String name) {
        return row.fields().get(indexes.get(name));
    }
}
