package com.yubi.bondengine.unit;

import com.yubi.bondengine.io.CsvFormatException;
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvTable;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvReaderTest {
    private final CsvReader csvReader = new CsvReader();

    @Test
    void readsQuotedCommasEscapedQuotesAndEmptyFields() throws Exception {
        CsvTable table = csvReader.read(
                new StringReader("name,note,empty\nBond,\"A, \"\"quoted\"\" value\",\n"),
                List.of("name", "note"));

        assertEquals(List.of("name", "note", "empty"), table.headers());
        assertEquals(List.of("Bond", "A, \"quoted\" value", ""), table.records().get(0).fields());
        assertEquals(2, table.records().get(0).lineNumber());
    }

    @Test
    void acceptsCrLfAndReportsMissingRequiredHeaders() throws Exception {
        CsvTable table = csvReader.read(
                new StringReader("name,value\r\nbond,100\r\n"),
                List.of("name", "value"));

        assertEquals(List.of("bond", "100"), table.records().get(0).fields());

        CsvFormatException exception = assertThrows(CsvFormatException.class, () -> csvReader.read(
                new StringReader("name\r\nbond\r\n"),
                List.of("name", "price")));
        assertTrue(exception.getMessage().contains("missing required header: price"));
    }

    @Test
    void reportsMalformedDataRowWithItsLineNumber() {
        CsvFormatException exception = assertThrows(CsvFormatException.class, () -> csvReader.read(
                new StringReader("name,value\nbond,\"unterminated\n"),
                List.of("name", "value")));

        assertEquals(2, exception.lineNumber());
    }

    @Test
    void reportsFieldCountMismatchWithItsLineNumber() {
        CsvFormatException exception = assertThrows(CsvFormatException.class, () -> csvReader.read(
                new StringReader("name,value\nbond\n"),
                List.of("name", "value")));

        assertEquals(2, exception.lineNumber());
    }
}
