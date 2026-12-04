package com.yubi.bondengine.batch;

import com.yubi.bondengine.domain.KernelType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public record BenchmarkOptions(
        List<Integer> recordCounts,
        List<Integer> workerCounts,
        List<KernelType> kernels,
        boolean appendResults) {

    public BenchmarkOptions {
        recordCounts = validatedPositiveValues(recordCounts, "recordCounts");
        workerCounts = validatedPositiveValues(workerCounts, "workerCounts");
        kernels = List.copyOf(Objects.requireNonNull(kernels, "kernels must not be null"));
        if (kernels.isEmpty() || kernels.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("At least one valid kernel is required");
        }
    }

    public static BenchmarkOptions parse(String[] arguments) {
        if (arguments.length == 0 || !"benchmark".equalsIgnoreCase(arguments[0])) {
            throw new IllegalArgumentException("Command must start with benchmark");
        }

        String records = null;
        String workers = null;
        String kernels = null;
        boolean append = false;
        for (int index = 1; index < arguments.length; index++) {
            String argument = arguments[index];
            if (argument.equals("--append")) {
                append = true;
                continue;
            }
            String option;
            String value;
            int separator = argument.indexOf('=');
            if (separator > 0) {
                option = argument.substring(0, separator);
                value = argument.substring(separator + 1);
            } else {
                option = argument;
                if (index + 1 >= arguments.length) {
                    throw new IllegalArgumentException("Missing value for " + option);
                }
                value = arguments[++index];
            }
            switch (option) {
                case "--records" -> records = value;
                case "--workers" -> workers = value;
                case "--kernel" -> kernels = value;
                default -> throw new IllegalArgumentException(
                        "Unsupported benchmark option: " + option);
            }
        }
        if (records == null || workers == null || kernels == null) {
            throw new IllegalArgumentException(
                    "Usage: benchmark --records N[,N...] --workers N[,N...] "
                            + "--kernel OPTIMIZED[,REFERENCE] [--append]");
        }
        return new BenchmarkOptions(
                parseIntegers(records, "--records"),
                parseIntegers(workers, "--workers"),
                parseKernels(kernels),
                append);
    }

    private static List<Integer> validatedPositiveValues(List<Integer> values, String name) {
        List<Integer> copy = List.copyOf(Objects.requireNonNull(values, name + " must not be null"));
        if (copy.isEmpty() || copy.stream().anyMatch(value -> value == null || value < 1)) {
            throw new IllegalArgumentException(name + " must contain positive values");
        }
        if (Set.copyOf(copy).size() != copy.size()) {
            throw new IllegalArgumentException(name + " must not contain duplicates");
        }
        return copy;
    }

    private static List<Integer> parseIntegers(String value, String option) {
        List<Integer> values = new ArrayList<>();
        for (String part : value.split(",")) {
            try {
                values.add(Integer.parseInt(part.trim()));
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(
                        option + " must contain comma-separated positive integers", exception);
            }
        }
        return List.copyOf(values);
    }

    private static List<KernelType> parseKernels(String value) {
        Set<KernelType> kernels = new LinkedHashSet<>();
        for (String part : value.split("[,|]")) {
            try {
                kernels.add(KernelType.valueOf(part.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "--kernel must contain OPTIMIZED and/or REFERENCE", exception);
            }
        }
        return List.copyOf(kernels);
    }
}
