package com.yubi.bondengine.api;

import com.yubi.bondengine.batch.BatchRunConfig;
import com.yubi.bondengine.domain.KernelType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class DashboardOutputsControllerTest {
    @TempDir
    Path outputDirectory;

    @Test
    void servesGeneratedOutputFilesWithoutTransformingTheirContents() throws Exception {
        String pricingCsv = "bond_id,status\nBOND-001,SUCCESS\n";
        String elasticityCsv = "data_type,yield\nSYNTHETIC,0.04\n";
        String summaryJson = "{\"total\":1}\n";
        Files.writeString(outputDirectory.resolve("pricing_results.csv"), pricingCsv);
        Files.writeString(outputDirectory.resolve("elasticity_results.csv"), elasticityCsv);
        Files.writeString(outputDirectory.resolve("run_summary.json"), summaryJson);

        DashboardOutputsController controller = controller();

        assertFileResponse(controller.pricingResults(), MediaType.parseMediaType("text/csv"), pricingCsv);
        assertFileResponse(controller.elasticityResults(), MediaType.parseMediaType("text/csv"), elasticityCsv);
        assertFileResponse(controller.runSummary(), MediaType.APPLICATION_JSON, summaryJson);
    }

    @Test
    void returnsNotFoundForMissingGeneratedFiles() {
        DashboardOutputsController controller = controller();

        assertEquals(404, controller.pricingResults().getStatusCode().value());
        assertEquals(404, controller.elasticityResults().getStatusCode().value());
        assertEquals(404, controller.runSummary().getStatusCode().value());
    }

    private DashboardOutputsController controller() {
        BatchRunConfig config = new BatchRunConfig(
                Path.of("data/sample_bonds.csv"),
                Path.of("data/market_data.csv"),
                Path.of("data/demand_observations.csv"),
                outputDirectory,
                KernelType.REFERENCE,
                List.of(new BigDecimal("0.04")),
                "BOND-001",
                "0.0.1-SNAPSHOT");
        return new DashboardOutputsController(config);
    }

    private static void assertFileResponse(
            ResponseEntity<Resource> response,
            MediaType contentType,
            String expectedContents) throws Exception {
        assertEquals(200, response.getStatusCode().value());
        assertEquals(contentType, response.getHeaders().getContentType());
        assertNotNull(response.getHeaders().getLastModified());
        assertEquals(
                expectedContents,
                new String(response.getBody().getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }
}
