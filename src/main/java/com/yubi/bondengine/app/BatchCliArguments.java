package com.yubi.bondengine.app;

import com.yubi.bondengine.batch.BatchProcessingMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class BatchCliArguments {
    private BatchCliArguments() {
    }

    public static String[] normalize(String[] arguments) {
        Objects.requireNonNull(arguments, "arguments must not be null");
        if (arguments.length == 0 || !"price".equalsIgnoreCase(arguments[0])) {
            return arguments.clone();
        }

        List<String> normalized = new ArrayList<>();
        for (int index = 1; index < arguments.length; index++) {
            String argument = arguments[index];
            if (argument.equals("--mode") || argument.equals("--workers")) {
                if (index + 1 >= arguments.length) {
                    throw new IllegalArgumentException("Missing value for " + argument);
                }
                normalized.add(propertyArgument(argument, arguments[++index]));
            } else if (argument.startsWith("--mode=")
                    || argument.startsWith("--workers=")) {
                int separator = argument.indexOf('=');
                normalized.add(propertyArgument(
                        argument.substring(0, separator),
                        argument.substring(separator + 1)));
            } else {
                normalized.add(argument);
            }
        }
        return normalized.toArray(String[]::new);
    }

    private static String propertyArgument(String option, String value) {
        if (value.isBlank()) {
            throw new IllegalArgumentException("Value for " + option + " must not be blank");
        }
        if (option.equals("--mode")) {
            BatchProcessingMode mode;
            try {
                mode = BatchProcessingMode.valueOf(value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "--mode must be SEQUENTIAL or PARALLEL", exception);
            }
            return "--bond-engine.batch.mode=" + mode.name();
        }
        try {
            int workers = Integer.parseInt(value);
            if (workers < 1) {
                throw new NumberFormatException("workers must be positive");
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "--workers must be a positive integer", exception);
        }
        return "--bond-engine.batch.workers=" + value;
    }
}
