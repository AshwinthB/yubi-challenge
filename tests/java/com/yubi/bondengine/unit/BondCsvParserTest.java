package com.yubi.bondengine.unit;

import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.io.BondCsvParser;
import com.yubi.bondengine.io.BondCsvRecord;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BondCsvParserTest {
    private final BondCsvParser parser = new BondCsvParser(KernelType.REFERENCE);

    @Test
    void readsEightValidAndFourInvalidSampleRowsWithoutStopping() throws Exception {
        List<BondCsvRecord> rows;
        try (var input = Files.newBufferedReader(Path.of("data", "sample_bonds.csv"))) {
            rows = parser.parse(input);
        }

        assertEquals(12, rows.size());
        assertEquals(8, rows.stream().filter(BondCsvRecord::valid).count(),
                () -> rows.stream().filter(row -> !row.valid())
                        .map(row -> row.bond().bondId() + ": " + row.validationResult().errors())
                        .toList().toString());
        assertEquals(4, rows.stream().filter(row -> !row.valid()).count());
        assertEquals(ValidationErrorCode.INVALID_COUPON_RATE, rows.get(8).validationResult().errors().get(0).code());
        assertEquals(ValidationErrorCode.INVALID_FREQUENCY, rows.get(9).validationResult().errors().get(0).code());
        assertEquals(ValidationErrorCode.INVALID_CURRENCY, rows.get(10).validationResult().errors().get(0).code());
        assertEquals(ValidationErrorCode.SETTLEMENT_BEFORE_ISSUE,
                rows.get(11).validationResult().errors().get(0).code());
    }

    @Test
    void keepsSettlementInPricingRequestAndRateAsDecimal() throws Exception {
        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(validValues()))).get(0);

        assertTrue(row.valid());
        assertEquals("0.0725", row.bond().couponRate().toPlainString());
        assertEquals("2026-01-15", row.pricingRequest().settlementDate().toString());
        assertEquals(KernelType.REFERENCE, row.pricingRequest().kernel());
    }

    @Test
    void recordsInvalidIsoDateForOnlyThatRow() throws Exception {
        List<String> values = validValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("issue_date"), "2025-13-01");

        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(values))).get(0);

        assertHasCode(row, ValidationErrorCode.INVALID_DATE);
    }

    @Test
    void recordsInvalidNumericInput() throws Exception {
        List<String> values = validValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("coupon_rate"), "seven-percent");

        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(values))).get(0);

        assertHasCode(row, ValidationErrorCode.INVALID_NUMBER);
    }

    @Test
    void recordsInvalidEnumInput() throws Exception {
        List<String> values = validValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("day_count"), "ACT_360ISH");

        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(values))).get(0);

        assertHasCode(row, ValidationErrorCode.INVALID_ENUM);
    }

    @Test
    void recordsInvalidBooleanInput() throws Exception {
        List<String> values = validValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("end_of_month"), "yes");

        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(values))).get(0);

        assertHasCode(row, ValidationErrorCode.INVALID_BOOLEAN);
    }

    @Test
    void recordsWrongFieldCountAsRowError() throws Exception {
        List<String> values = validValues();
        values.remove(values.size() - 1);

        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(values))).get(0);

        assertHasCode(row, ValidationErrorCode.CSV_FIELD_COUNT);
    }

    @Test
    void continuesParsingAfterARowWithTheWrongFieldCount() throws Exception {
        List<String> shortRow = validValues();
        shortRow.remove(shortRow.size() - 1);
        String input = String.join(",", BondCsvParser.REQUIRED_HEADERS) + "\n"
                + String.join(",", shortRow) + "\n"
                + String.join(",", validValues()) + "\n";

        List<BondCsvRecord> rows = parser.parse(new StringReader(input));

        assertEquals(2, rows.size());
        assertHasCode(rows.get(0), ValidationErrorCode.CSV_FIELD_COUNT);
        assertTrue(rows.get(1).valid());
    }

    @Test
    void collectsSeveralValidationErrorsFromOneCsvRow() throws Exception {
        List<String> values = validValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("currency"), "US1");
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("face_value"), "0");
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("coupon_rate"), "1.5");

        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(values))).get(0);

        assertFalse(row.valid());
        assertTrue(row.validationResult().errors().stream()
                .anyMatch(error -> error.code() == ValidationErrorCode.INVALID_CURRENCY));
        assertTrue(row.validationResult().errors().stream()
                .anyMatch(error -> error.code() == ValidationErrorCode.NON_POSITIVE_FACE));
        assertTrue(row.validationResult().errors().stream()
                .anyMatch(error -> error.code() == ValidationErrorCode.INVALID_COUPON_RATE));
    }

    @Test
    void reportsMissingRequiredField() throws Exception {
        List<String> values = validValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("currency"), "");

        BondCsvRecord row = parser.parse(new StringReader(csvWithRow(values))).get(0);

        assertHasCode(row, ValidationErrorCode.MISSING_FIELD);
    }

    private static List<String> validValues() {
        return new ArrayList<>(List.of(
                "BOND-TEST",
                "USD",
                "10000",
                "0.0725",
                "2",
                "2025-01-15",
                "2025-07-15",
                "2030-01-15",
                "ACT_ACT_ICMA",
                "FIXED_PER_PERIOD",
                "PERIODIC_COUPON_YIELD_STREET",
                "UNADJUSTED",
                "US",
                "false",
                "100",
                "2026-01-15",
                "0.05",
                ""));
    }

    private static String csvWithRow(List<String> values) {
        return String.join(",", BondCsvParser.REQUIRED_HEADERS) + "\n"
                + String.join(",", values) + "\n";
    }

    private static void assertHasCode(BondCsvRecord row, ValidationErrorCode expectedCode) {
        assertFalse(row.valid());
        assertTrue(row.validationResult().errors().stream().anyMatch(error -> error.code() == expectedCode),
                () -> "Expected validation error " + expectedCode + " but got "
                        + row.validationResult().errors());
    }
}
