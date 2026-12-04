package com.yubi.bondengine.io;

import java.util.List;

public record CsvTable(List<String> headers, List<CsvRecord> records) {
    public CsvTable {
        headers = List.copyOf(headers);
        records = List.copyOf(records);
    }
}
