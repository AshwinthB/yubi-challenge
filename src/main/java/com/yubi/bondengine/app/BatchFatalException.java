package com.yubi.bondengine.app;

public final class BatchFatalException extends RuntimeException {
    public BatchFatalException(String message, Throwable cause) {
        super(message, cause);
    }

    public BatchFatalException(String message) {
        super(message);
    }
}
