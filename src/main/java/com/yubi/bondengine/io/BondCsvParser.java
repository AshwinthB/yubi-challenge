package com.yubi.bondengine.io;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.domain.ValidationResult;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.validation.BondValidator;
import com.yubi.bondengine.validation.ValidationService;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class BondCsvParser {
    public static final List<String> REQUIRED_HEADERS = List.of(
            "bond_id",
            "currency",
            "face_value",
            "coupon_rate",
            "frequency",
            "issue_date",
            "first_coupon_date",
            "maturity_date",
            "day_count",
            "coupon_policy",
            "yield_convention",
            "business_day_convention",
            "calendar_id",
            "end_of_month",
            "redemption_per_100",
            "settlement_date",
            "yield",
            "market_clean_price");

    private final CsvReader csvReader;
    private final ValidationService validationService;
    private final KernelType kernel;

    public BondCsvParser(KernelType kernel) {
        this(new CsvReader(), new ValidationService(), kernel);
    }

    public BondCsvParser(CsvReader csvReader, BondValidator bondValidator, KernelType kernel) {
        this(csvReader, new ValidationService(bondValidator), kernel);
    }

    public BondCsvParser(
            CsvReader csvReader, ValidationService validationService, KernelType kernel) {
        this.csvReader = Objects.requireNonNull(csvReader, "csvReader must not be null");
        this.validationService = Objects.requireNonNull(
                validationService, "validationService must not be null");
        this.kernel = Objects.requireNonNull(kernel, "kernel must be selected explicitly");
    }

    public List<BondCsvRecord> parse(Reader input) throws IOException {
        CsvTable table = csvReader.readRows(input, REQUIRED_HEADERS);
        Map<String, Integer> headerIndexes = headerIndexes(table.headers());
        List<BondCsvRecord> results = new ArrayList<>(table.records().size());

        for (CsvRecord row : table.records()) {
            results.add(parseRow(row, headerIndexes, table.headers().size()));
        }
        return List.copyOf(results);
    }

    private BondCsvRecord parseRow(CsvRecord row, Map<String, Integer> headerIndexes, int expectedFieldCount) {
        ParseContext context = new ParseContext(row, headerIndexes);
        if (row.fields().size() != expectedFieldCount) {
            context.addError("row", ValidationErrorCode.CSV_FIELD_COUNT,
                    "Expected " + expectedFieldCount + " fields but found " + row.fields().size());
        }

        Bond bond = new Bond(
                context.text("bond_id"),
                context.text("currency"),
                context.decimal("face_value", "faceValue"),
                context.decimal("coupon_rate", "couponRate"),
                context.integer("frequency", "couponFrequency", -1),
                context.date("issue_date", "issueDate"),
                context.date("first_coupon_date", "firstCouponDate"),
                context.date("maturity_date", "maturityDate"),
                context.enumeration("day_count", "dayCount", DayCountBasis.class),
                context.enumeration("coupon_policy", "couponPolicy", CouponAmountPolicy.class),
                context.enumeration("yield_convention", "yieldConvention", YieldConvention.class),
                context.enumeration(
                        "business_day_convention", "businessDayConvention", BusinessDayConvention.class),
                context.text("calendar_id"),
                context.bool("end_of_month", "endOfMonth"),
                context.decimal("redemption_per_100", "redemptionPer100"));

        BigDecimal yield = context.decimal("yield", "yield");
        BigDecimal marketPrice = context.decimal("market_clean_price", "marketCleanPricePer100");
        LocalDate settlementDate = context.date("settlement_date", "settlementDate");
        PricingRequest request = new PricingRequest(bond, settlementDate, yield, marketPrice, kernel);

        List<ValidationError> errors = new ArrayList<>(context.errors());
        for (ValidationError error : validationService.validate(request, true).errors()) {
            if (!context.shadows(error)
                    && !(error.code() == ValidationErrorCode.AMBIGUOUS_PRICING_INPUT
                    && errors.stream().anyMatch(existing ->
                    existing.code() == ValidationErrorCode.AMBIGUOUS_PRICING_INPUT))) {
                errors.add(error);
            }
        }

        return new BondCsvRecord(
                row.lineNumber(), bond, request, ValidationResult.fromErrors(errors));
    }

    private static Map<String, Integer> headerIndexes(List<String> headers) {
        Map<String, Integer> indexes = new HashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            indexes.put(headers.get(index), index);
        }
        return indexes;
    }

    private static final class ParseContext {
        private final CsvRecord row;
        private final Map<String, Integer> headerIndexes;
        private final List<ValidationError> errors = new ArrayList<>();
        private final Set<String> failedFields = new HashSet<>();

        private ParseContext(CsvRecord row, Map<String, Integer> headerIndexes) {
            this.row = row;
            this.headerIndexes = headerIndexes;
        }

        private String raw(String column) {
            Integer index = headerIndexes.get(column);
            if (index == null || index >= row.fields().size()) {
                return null;
            }
            return row.fields().get(index);
        }

        private String text(String column) {
            return raw(column);
        }

        private BigDecimal decimal(String column, String field) {
            String value = raw(column);
            if (isEmpty(value)) {
                return null;
            }
            try {
                return new BigDecimal(value);
            } catch (NumberFormatException exception) {
                addError(field, ValidationErrorCode.INVALID_NUMBER, "Invalid decimal value: " + value);
                failedFields.add(field);
                return null;
            }
        }

        private int integer(String column, String field, int invalidValue) {
            String value = raw(column);
            if (isEmpty(value)) {
                addError(field, ValidationErrorCode.MISSING_FIELD, field + " is required");
                failedFields.add(field);
                return invalidValue;
            }
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException exception) {
                addError(field, ValidationErrorCode.INVALID_NUMBER, "Invalid integer value: " + value);
                failedFields.add(field);
                return invalidValue;
            }
        }

        private LocalDate date(String column, String field) {
            String value = raw(column);
            if (isEmpty(value)) {
                return null;
            }
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException exception) {
                addError(field, ValidationErrorCode.INVALID_DATE,
                        "Date must use ISO yyyy-MM-dd format: " + value);
                failedFields.add(field);
                return null;
            }
        }

        private <E extends Enum<E>> E enumeration(String column, String field, Class<E> enumType) {
            String value = raw(column);
            if (isEmpty(value)) {
                return null;
            }
            try {
                return Enum.valueOf(enumType, value);
            } catch (IllegalArgumentException exception) {
                addError(field, ValidationErrorCode.INVALID_ENUM,
                        "Unsupported " + field + " value: " + value);
                failedFields.add(field);
                return null;
            }
        }

        private boolean bool(String column, String field) {
            String value = raw(column);
            if (isEmpty(value)) {
                addError(field, ValidationErrorCode.MISSING_FIELD, field + " is required");
                failedFields.add(field);
                return false;
            }
            if ("true".equals(value)) {
                return true;
            }
            if ("false".equals(value)) {
                return false;
            }
            addError(field, ValidationErrorCode.INVALID_BOOLEAN,
                    "Boolean value must be exactly true or false");
            failedFields.add(field);
            return false;
        }

        private List<ValidationError> errors() {
            return List.copyOf(errors);
        }

        private void addError(String field, ValidationErrorCode code, String message) {
            errors.add(new ValidationError(field, code, message));
        }

        private boolean shadows(ValidationError error) {
            if (failedFields.contains(error.field())) {
                return true;
            }
            return switch (error.code()) {
                case MATURITY_NOT_AFTER_ISSUE ->
                        failedFields.contains("issueDate") || failedFields.contains("maturityDate");
                case SETTLEMENT_BEFORE_ISSUE ->
                        failedFields.contains("issueDate") || failedFields.contains("settlementDate");
                case SETTLEMENT_NOT_BEFORE_MATURITY ->
                        failedFields.contains("maturityDate") || failedFields.contains("settlementDate");
                case ZERO_COUPON_WITH_RATE ->
                        failedFields.contains("couponFrequency") || failedFields.contains("couponRate");
                case UNSUPPORTED_STUB ->
                        failedFields.contains("issueDate")
                                || failedFields.contains("maturityDate")
                                || failedFields.contains("couponFrequency")
                                || failedFields.contains("firstCouponDate")
                                || failedFields.contains("endOfMonth");
                case INVALID_FREQUENCY -> failedFields.contains("couponFrequency");
                case INVALID_COUPON_RATE -> failedFields.contains("couponRate");
                case YIELD_OUT_OF_RANGE -> failedFields.contains("yield");
                default -> false;
            };
        }

        private static boolean isEmpty(String value) {
            return value == null || value.isBlank();
        }
    }
}
