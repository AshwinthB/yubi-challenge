package com.yubi.bondengine.io;

import com.yubi.bondengine.batch.PricingOutputRow;

import java.io.IOException;
import java.io.StringWriter;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

public final class PricingResultsCsvWriter {
    public static final List<String> HEADERS = List.of(
            "bond_id",
            "status",
            "kernel",
            "settlement_date",
            "yield",
            "clean_price_per_100",
            "accrued_per_100",
            "dirty_price_per_100",
            "macaulay_duration",
            "modified_duration",
            "convexity",
            "dv01_per_100",
            "yield_source",
            "market_snapshot_id",
            "error_code",
            "error_message");

    private final CsvWriter csvWriter;

    public PricingResultsCsvWriter() {
        this(new CsvWriter());
    }

    public PricingResultsCsvWriter(CsvWriter csvWriter) {
        this.csvWriter = csvWriter;
    }

    public byte[] write(List<PricingOutputRow> rows) throws IOException {
        StringWriter output = new StringWriter();
        csvWriter.write(output, HEADERS, rows.stream().map(row -> List.of(
                value(row.bondId()),
                value(row.status()),
                row.kernel().name(),
                value(row.settlementDate()),
                decimal(row.yield()),
                decimal(row.cleanPricePer100()),
                decimal(row.accruedPer100()),
                decimal(row.dirtyPricePer100()),
                decimal(row.macaulayDuration()),
                decimal(row.modifiedDuration()),
                decimal(row.convexity()),
                decimal(row.dv01Per100()),
                value(row.yieldSource()),
                value(row.marketSnapshotId()),
                value(row.errorCode()),
                value(row.errorMessage()))).toList());
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String decimal(BigDecimal value) {
        if (value == null) {
            return "";
        }
        DecimalFormat format = new DecimalFormat(
                "0.0000000000", DecimalFormatSymbols.getInstance(Locale.ROOT));
        format.setRoundingMode(RoundingMode.HALF_EVEN);
        return format.format(value);
    }

    private static String value(Object value) {
        return value == null ? "" : value.toString();
    }
}
