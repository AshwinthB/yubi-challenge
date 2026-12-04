package com.yubi.bondengine.unit;

import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvWriter;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CsvWriterTest {
    @Test
    void writesCsvThatRoundTripsQuotedFieldsAndEmptyValues() throws Exception {
        StringWriter output = new StringWriter();
        List<String> headers = List.of("name", "description", "empty");
        List<List<String>> rows = List.of(List.of("bond", "A, \"quoted\" item", ""));

        new CsvWriter().write(output, headers, rows);
        var parsed = new CsvReader().read(new StringReader(output.toString()), headers);

        assertEquals(rows.get(0), parsed.records().get(0).fields());
    }
}
