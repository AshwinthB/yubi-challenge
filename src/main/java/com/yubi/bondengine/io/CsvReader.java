package com.yubi.bondengine.io;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class CsvReader {
    public CsvTable read(Reader input, List<String> requiredHeaders) throws IOException {
        CsvTable table = readRows(input, requiredHeaders);
        for (CsvRecord record : table.records()) {
            if (record.fields().size() != table.headers().size()) {
                throw new CsvFormatException(
                        record.lineNumber(),
                        "expected " + table.headers().size() + " fields but found " + record.fields().size());
            }
        }
        return table;
    }

    public CsvTable readRows(Reader input, List<String> requiredHeaders) throws IOException {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(requiredHeaders, "requiredHeaders must not be null");

        List<CsvRecord> parsedRecords = parse(input);
        if (parsedRecords.isEmpty()) {
            throw new CsvFormatException(1, "missing header row");
        }

        CsvRecord headerRecord = parsedRecords.get(0);
        List<String> headers = headerRecord.fields();
        validateHeaders(headers, requiredHeaders);

        return new CsvTable(headers, parsedRecords.subList(1, parsedRecords.size()));
    }

    private static List<CsvRecord> parse(Reader input) throws IOException {
        StringBuilder text = new StringBuilder();
        char[] buffer = new char[4096];
        int count;
        while ((count = input.read(buffer)) != -1) {
            text.append(buffer, 0, count);
        }

        List<CsvRecord> records = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean afterQuote = false;
        boolean recordTouched = false;
        int line = 1;
        int recordStartLine = 1;

        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);

            if (inQuotes) {
                if (current == '"') {
                    if (index + 1 < text.length() && text.charAt(index + 1) == '"') {
                        field.append('"');
                        index++;
                    } else {
                        inQuotes = false;
                        afterQuote = true;
                    }
                } else if (current == '\n') {
                    field.append('\n');
                    line++;
                } else if (current == '\r') {
                    if (index + 1 >= text.length() || text.charAt(index + 1) != '\n') {
                        throw new CsvFormatException(line, "bare carriage return inside quoted field");
                    }
                    field.append("\r\n");
                    index++;
                    line++;
                } else {
                    field.append(current);
                }
                continue;
            }

            if (afterQuote) {
                if (current == ',') {
                    fields.add(field.toString());
                    field.setLength(0);
                    afterQuote = false;
                    recordTouched = true;
                } else if (current == '\n' || current == '\r') {
                    if (current == '\r') {
                        if (index + 1 >= text.length() || text.charAt(index + 1) != '\n') {
                            throw new CsvFormatException(line, "bare carriage return outside quoted field");
                        }
                        index++;
                    }
                    fields.add(field.toString());
                    records.add(new CsvRecord(recordStartLine, fields));
                    fields = new ArrayList<>();
                    field.setLength(0);
                    afterQuote = false;
                    recordTouched = false;
                    line++;
                    recordStartLine = line;
                } else {
                    throw new CsvFormatException(line, "unexpected character after closing quote");
                }
                continue;
            }

            if (current == '"') {
                if (field.length() != 0) {
                    throw new CsvFormatException(line, "quote inside unquoted field");
                }
                inQuotes = true;
                recordTouched = true;
            } else if (current == ',') {
                fields.add(field.toString());
                field.setLength(0);
                recordTouched = true;
            } else if (current == '\n' || current == '\r') {
                if (current == '\r') {
                    if (index + 1 >= text.length() || text.charAt(index + 1) != '\n') {
                        throw new CsvFormatException(line, "bare carriage return outside quoted field");
                    }
                    index++;
                }
                fields.add(field.toString());
                records.add(new CsvRecord(recordStartLine, fields));
                fields = new ArrayList<>();
                field.setLength(0);
                recordTouched = false;
                line++;
                recordStartLine = line;
            } else {
                field.append(current);
                recordTouched = true;
            }
        }

        if (inQuotes) {
            throw new CsvFormatException(recordStartLine, "unterminated quoted field");
        }
        if (recordTouched || afterQuote || !fields.isEmpty() || field.length() > 0) {
            fields.add(field.toString());
            records.add(new CsvRecord(recordStartLine, fields));
        }
        return records;
    }

    private static void validateHeaders(List<String> headers, List<String> requiredHeaders)
            throws CsvFormatException {
        Set<String> uniqueHeaders = new HashSet<>();
        for (String header : headers) {
            if (header.isBlank()) {
                throw new CsvFormatException(1, "header names must not be blank");
            }
            if (!uniqueHeaders.add(header)) {
                throw new CsvFormatException(1, "duplicate header: " + header);
            }
        }
        for (String requiredHeader : requiredHeaders) {
            if (!headers.contains(requiredHeader)) {
                throw new CsvFormatException(1, "missing required header: " + requiredHeader);
            }
        }
    }
}
