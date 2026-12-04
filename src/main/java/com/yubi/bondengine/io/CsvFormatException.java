package com.yubi.bondengine.io;

import java.io.IOException;

public class CsvFormatException extends IOException {
    private final int lineNumber;

    public CsvFormatException(int lineNumber, String message) {
        super("CSV line " + lineNumber + ": " + message);
        this.lineNumber = lineNumber;
    }

    public CsvFormatException(int lineNumber, String message, Throwable cause) {
        super("CSV line " + lineNumber + ": " + message, cause);
        this.lineNumber = lineNumber;
    }

    public int lineNumber() {
        return lineNumber;
    }
}
