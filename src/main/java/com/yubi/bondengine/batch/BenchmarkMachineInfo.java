package com.yubi.bondengine.batch;

public record BenchmarkMachineInfo(
        String jvmVersion,
        String osName,
        String osVersion,
        String osArchitecture,
        int availableProcessors,
        long maxHeapBytes) {

    public static BenchmarkMachineInfo current() {
        Runtime runtime = Runtime.getRuntime();
        return new BenchmarkMachineInfo(
                System.getProperty("java.version"),
                System.getProperty("os.name"),
                System.getProperty("os.version"),
                System.getProperty("os.arch"),
                runtime.availableProcessors(),
                runtime.maxMemory());
    }

    public long usedHeapBytes() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }
}
