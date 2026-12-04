package com.yubi.bondengine.io;

import java.io.IOException;
import java.io.Writer;
import java.util.List;
import java.util.Objects;

public class CsvWriter {
    public void write(Writer output, List<String> headers, Iterable<List<String>> rows) throws IOException {
        Objects.requireNonNull(output, "output must not be null");
        Objects.requireNonNull(headers, "headers must not be null");
        Objects.requireNonNull(rows, "rows must not be null");

        writeRow(output, headers);
        for (List<String> row : rows) {
            if (row.size() != headers.size()) {
                throw new IllegalArgumentException(
                        "Expected " + headers.size() + " fields but found " + row.size());
            }
            writeRow(output, row);
        }
    }

    private static void writeRow(Writer output, List<String> fields) throws IOException {
        for (int index = 0; index < fields.size(); index++) {
            if (index > 0) {
                output.write(',');
            }
            String value = Objects.requireNonNull(fields.get(index), "CSV fields must not be null");
            boolean quote = value.indexOf(',') >= 0
                    || value.indexOf('"') >= 0
                    || value.indexOf('\r') >= 0
                    || value.indexOf('\n') >= 0;
            if (quote) {
                output.write('"');
                for (int characterIndex = 0; characterIndex < value.length(); characterIndex++) {
                    char character = value.charAt(characterIndex);
                    if (character == '"') {
                        output.write("\"\"");
                    } else {
                        output.write(character);
                    }
                }
                output.write('"');
            } else {
                output.write(value);
            }
        }
        output.write("\r\n");
    }
}
