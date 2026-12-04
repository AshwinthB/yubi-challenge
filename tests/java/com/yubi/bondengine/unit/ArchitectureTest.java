package com.yubi.bondengine.unit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;

class ArchitectureTest {
    private static final List<String> CORE_PACKAGES = List.of(
            "domain",
            "validation",
            "daycount",
            "calendar",
            "schedule",
            "cashflow",
            "accrual",
            "pricing",
            "yieldsolver",
            "risk",
            "marketdata",
            "elasticity",
            "batch",
            "io");

    @Test
    void financialCoreSourcesDoNotImportSpring() throws IOException {
        Path basePath = Path.of("src", "main", "java", "com", "yubi", "bondengine");

        for (String packageName : CORE_PACKAGES) {
            Path packagePath = basePath.resolve(packageName);
            if (!Files.exists(packagePath)) {
                continue;
            }
            try (var sourceFiles = Files.walk(packagePath)) {
                for (Path sourceFile : sourceFiles.filter(path -> path.toString().endsWith(".java")).toList()) {
                    String source = Files.readString(sourceFile);
                    assertFalse(
                            source.contains("org.springframework"),
                            () -> sourceFile + " must not depend on Spring");
                }
            }
        }
    }
}
