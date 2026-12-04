package com.yubi.bondengine.daycount;

public class UnsupportedConventionException extends IllegalArgumentException {
    public UnsupportedConventionException(String basis) {
        super("Unsupported day-count basis: " + basis);
    }
}
