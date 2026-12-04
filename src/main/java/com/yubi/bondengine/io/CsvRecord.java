package com.yubi.bondengine.io;

import java.util.List;

public record CsvRecord(int lineNumber, List<String> fields) {
    public CsvRecord {
        fields = List.copyOf(fields);
    }
}
