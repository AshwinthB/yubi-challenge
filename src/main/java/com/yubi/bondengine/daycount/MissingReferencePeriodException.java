package com.yubi.bondengine.daycount;

public class MissingReferencePeriodException extends IllegalArgumentException {
    public MissingReferencePeriodException(String message) {
        super(message);
    }
}
