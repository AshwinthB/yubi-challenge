package com.yubi.bondengine.api;

import com.yubi.bondengine.batch.BatchRunConfig;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@RestController
@RequestMapping("/api/v1/dashboard/outputs")
public final class DashboardOutputsController {
    private final Path outputDirectory;

    public DashboardOutputsController(BatchRunConfig config) {
        this.outputDirectory = config.outputDirectory().toAbsolutePath().normalize();
    }

    @GetMapping(value = "/pricing-results", produces = "text/csv")
    public ResponseEntity<Resource> pricingResults() {
        return outputFile("pricing_results.csv", MediaType.parseMediaType("text/csv"));
    }

    @GetMapping(value = "/elasticity-results", produces = "text/csv")
    public ResponseEntity<Resource> elasticityResults() {
        return outputFile("elasticity_results.csv", MediaType.parseMediaType("text/csv"));
    }

    @GetMapping(value = "/run-summary", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Resource> runSummary() {
        return outputFile("run_summary.json", MediaType.APPLICATION_JSON);
    }

    private ResponseEntity<Resource> outputFile(String fileName, MediaType mediaType) {
        Path file = outputDirectory.resolve(fileName);
        if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .cacheControl(CacheControl.noStore())
                    .lastModified(Files.getLastModifiedTime(file).toMillis())
                    .body(new FileSystemResource(file));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read generated output file: " + fileName, exception);
        }
    }
}
