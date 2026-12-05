package com.yubi.bondengine.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yubi.bondengine.api.dto.BondDto;
import com.yubi.bondengine.api.dto.CashFlowsRequestDto;
import com.yubi.bondengine.api.dto.DemandObservationDto;
import com.yubi.bondengine.api.dto.ElasticityRequestDto;
import com.yubi.bondengine.api.dto.PriceRequestDto;
import com.yubi.bondengine.api.dto.YieldRequestDto;
import com.yubi.bondengine.api.mapper.ApiMapper;
import com.yubi.bondengine.app.BatchExecutionService;
import com.yubi.bondengine.app.BondEngineApplication;
import com.yubi.bondengine.batch.BatchRunConfig;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
        classes = BondEngineApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "bond-engine.mode=server")
class FinancialApiTest {
    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BatchExecutionService batchExecutionService;

    @Autowired
    private BatchRunConfig defaultConfig;

    @Autowired
    private ApiMapper apiMapper;

    @Autowired
    private PricingEngineFacade pricingEngine;

    @Autowired
    private MarketDataSnapshot marketDataSnapshot;

    @Test
    void priceSerializesBigDecimalWithTenPlacesAndPromptFourPar() throws Exception {
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/api/v1/price",
                new PriceRequestDto(
                        promptFourBond(),
                        LocalDate.of(2026, 3, 15),
                        new BigDecimal("0.08"),
                        null,
                        "REFERENCE"),
                String.class);

        assertEquals(200, response.getStatusCode().value());
        JsonNode body = objectMapper.readTree(response.getBody());
        assertEquals("100.0000000000", body.get("cleanPricePer100").textValue());
        assertEquals("100.0000000000", body.get("dirtyPricePer100").textValue());
        assertEquals("SUCCESS", body.get("status").textValue());
    }

    @Test
    void interactivePriceAndCashFlowEndpointsMatchTheJavaFinancialFacade() throws Exception {
        BondDto bondDto = promptFourBond();
        LocalDate settlementDate = LocalDate.of(2026, 3, 15);
        var bond = apiMapper.toBond(bondDto);

        for (KernelType kernel : KernelType.values()) {
            BigDecimal requestedYield = new BigDecimal("0.08");
            ResponseEntity<String> response = restTemplate.postForEntity(
                    "/api/v1/price",
                    new PriceRequestDto(
                            bondDto, settlementDate, requestedYield, null, kernel.name()),
                    String.class);

            assertEquals(200, response.getStatusCode().value());
            JsonNode body = objectMapper.readTree(response.getBody());
            var expected = pricingEngine.price(
                    new PricingRequest(bond, settlementDate, requestedYield, null, kernel),
                    marketDataSnapshot);
            assertDecimalEquals(expected.cleanPricePer100(), body.get("cleanPricePer100").textValue());
            assertDecimalEquals(expected.dirtyPricePer100(), body.get("dirtyPricePer100").textValue());
            assertDecimalEquals(expected.accruedPer100(), body.get("accruedPer100").textValue());
            assertDecimalEquals(expected.macaulayDuration(), body.get("macaulayDuration").textValue());
            assertDecimalEquals(expected.modifiedDuration(), body.get("modifiedDuration").textValue());
            assertDecimalEquals(expected.dv01Per100(), body.get("dv01Per100").textValue());
        }

        ResponseEntity<String> cashFlowsResponse = restTemplate.postForEntity(
                "/api/v1/cashflows",
                new CashFlowsRequestDto(bondDto, settlementDate),
                String.class);
        assertEquals(200, cashFlowsResponse.getStatusCode().value());
        JsonNode cashFlowsBody = objectMapper.readTree(cashFlowsResponse.getBody());
        var expectedCashFlows = pricingEngine.cashFlows(bond, settlementDate);
        assertEquals(
                expectedCashFlows.futureCashFlows().size(),
                cashFlowsBody.get("futureCashFlows").size());
        assertEquals(
                expectedCashFlows.couponPeriodCounts().previousCouponDate().toString(),
                cashFlowsBody.get("previousCouponDate").textValue());
        assertEquals(
                expectedCashFlows.couponPeriodCounts().nextCouponDate().toString(),
                cashFlowsBody.get("nextCouponDate").textValue());
        for (int index = 0; index < expectedCashFlows.futureCashFlows().size(); index++) {
            var expectedFlow = expectedCashFlows.futureCashFlows().get(index);
            JsonNode actualFlow = cashFlowsBody.get("futureCashFlows").get(index);
            assertEquals(expectedFlow.unadjustedDate().toString(), actualFlow.get("unadjustedDate").textValue());
            assertEquals(expectedFlow.accrualStart().toString(), actualFlow.get("accrualStart").textValue());
            assertEquals(expectedFlow.accrualEnd().toString(), actualFlow.get("accrualEnd").textValue());
            assertDecimalEquals(expectedFlow.couponAmount(), actualFlow.get("couponAmountPer100").textValue());
            assertDecimalEquals(expectedFlow.principalAmount(), actualFlow.get("principalAmountPer100").textValue());
            assertDecimalEquals(expectedFlow.total(), actualFlow.get("totalPer100").textValue());
        }
    }

    @Test
    void invalidInputReturnsFourHundredWithValidationCodes() throws Exception {
        BondDto invalidBond = new BondDto(
                "BAD-RATE", "USD", new BigDecimal("100000"), new BigDecimal("1.2"), 2,
                LocalDate.of(2025, 3, 15), LocalDate.of(2025, 9, 15),
                LocalDate.of(2030, 3, 15), "ACT_ACT_ICMA", "FIXED_PER_PERIOD",
                "PERIODIC_COUPON_YIELD_STREET", "UNADJUSTED", "TEST", false,
                new BigDecimal("100"));

        ResponseEntity<String> response = restTemplate.postForEntity(
                "/api/v1/price",
                new PriceRequestDto(
                        invalidBond, LocalDate.of(2026, 3, 15),
                        new BigDecimal("0.08"), null, null),
                String.class);

        assertEquals(400, response.getStatusCode().value());
        JsonNode errors = objectMapper.readTree(response.getBody()).get("errors");
        assertTrue(errors.toString().contains("INVALID_COUPON_RATE"));
    }

    @Test
    void unsupportedStubReturnsFourTwentyTwo() throws Exception {
        BondDto stubBond = new BondDto(
                "STUB", "USD", new BigDecimal("100000"), new BigDecimal("0.08"), 2,
                LocalDate.of(2025, 1, 15), LocalDate.of(2025, 8, 15),
                LocalDate.of(2030, 1, 15), "ACT_ACT_ICMA", "FIXED_PER_PERIOD",
                "PERIODIC_COUPON_YIELD_STREET", "UNADJUSTED", "TEST", false,
                new BigDecimal("100"));

        ResponseEntity<String> response = restTemplate.postForEntity(
                "/api/v1/price",
                new PriceRequestDto(
                        stubBond, LocalDate.of(2026, 3, 15),
                        new BigDecimal("0.08"), null, null),
                String.class);

        assertEquals(422, response.getStatusCode().value());
        assertEquals("UNSUPPORTED_STUB",
                objectMapper.readTree(response.getBody()).get("code").textValue());
    }

    @Test
    void yieldCashflowsAndElasticityEndpointsReturnResults() throws Exception {
        ResponseEntity<String> yieldResponse = restTemplate.postForEntity(
                "/api/v1/yield",
                new YieldRequestDto(
                        promptFourBond(),
                        LocalDate.of(2026, 3, 15),
                        new BigDecimal("100"),
                        "REFERENCE"),
                String.class);
        assertEquals(200, yieldResponse.getStatusCode().value());
        assertEquals("0.0800000000",
                objectMapper.readTree(yieldResponse.getBody()).get("yield").textValue());

        ResponseEntity<String> cashFlowsResponse = restTemplate.postForEntity(
                "/api/v1/cashflows",
                new CashFlowsRequestDto(promptFourBond(), LocalDate.of(2026, 3, 15)),
                String.class);
        assertEquals(200, cashFlowsResponse.getStatusCode().value());
        JsonNode cashFlows = objectMapper.readTree(cashFlowsResponse.getBody());
        assertTrue(cashFlows.get("futureCashFlows").size() > 0);
        assertTrue(cashFlows.has("aDays"));
        assertTrue(cashFlows.has("eDays"));
        assertTrue(cashFlows.has("dscDays"));

        ElasticityRequestDto elasticityRequest = new ElasticityRequestDto(
                List.of(
                        observation("O1", "100", "1000"),
                        observation("O2", "101", "900"),
                        observation("O3", "102", "800")),
                List.of(new BigDecimal("0.04")),
                promptFourBond(),
                LocalDate.of(2026, 3, 15),
                "REFERENCE");
        ResponseEntity<String> elasticityResponse = restTemplate.postForEntity(
                "/api/v1/elasticity", elasticityRequest, String.class);
        assertEquals(200, elasticityResponse.getStatusCode().value());
        JsonNode elasticity = objectMapper.readTree(elasticityResponse.getBody());
        assertEquals(3, elasticity.get("n").intValue());
        assertEquals(1, elasticity.get("candidates").size());
        assertTrue(elasticity.get("candidates").get(0).get("expectedQuantity").isTextual());
    }

    @Test
    void cashflowsReturnsConventionDerivedNegativeThirtyEDsc() throws Exception {
        BondDto bond = new BondDto(
                "BOND-001100",
                "USD",
                new BigDecimal("1000000000"),
                new BigDecimal("0.475224"),
                4,
                LocalDate.of(2055, 11, 30),
                LocalDate.of(2056, 2, 29),
                LocalDate.of(2065, 11, 30),
                "THIRTY_E_360",
                "ACCRUAL_BASED",
                "PERIODIC_COUPON_YIELD_STREET",
                "UNADJUSTED",
                "USD",
                false,
                new BigDecimal("120"));
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/api/v1/cashflows",
                new CashFlowsRequestDto(bond, LocalDate.of(2062, 5, 29)),
                String.class);

        assertEquals(200, response.getStatusCode().value());
        JsonNode counts = objectMapper.readTree(response.getBody());
        assertEquals("91.0000000000", counts.get("aDays").asText());
        assertEquals("90.0000000000", counts.get("eDays").asText());
        assertEquals("-1.0000000000", counts.get("dscDays").asText());
    }

    @Test
    void conventionsListsAllDayCountsAndUnsupportedFeatures() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity(
                "/api/v1/conventions", String.class);

        assertEquals(200, response.getStatusCode().value());
        JsonNode body = objectMapper.readTree(response.getBody());
        assertEquals(6, body.get("dayCounts").size());
        assertTrue(body.get("unsupportedFeatures").toString().contains("EX_COUPON"));
        assertTrue(body.get("unsupportedFeatures").toString().contains("IRREGULAR_STUBS"));
    }

    @Test
    void batchUploadReturnsExactlyTheBatchPricingCsvBytes(@TempDir Path temp) throws Exception {
        BatchRunConfig runConfig = new BatchRunConfig(
                defaultConfig.bondsInput(),
                defaultConfig.marketInput(),
                defaultConfig.demandInput(),
                temp.resolve("batch"),
                KernelType.REFERENCE,
                defaultConfig.candidateYields(),
                defaultConfig.elasticityTargetBondId(),
                defaultConfig.engineVersion());
        var batch = batchExecutionService.execute(runConfig);
        byte[] expected = Files.readAllBytes(batch.pricingResults());
        byte[] sample = Files.readAllBytes(defaultConfig.bondsInput());

        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentDispositionFormData("file", "sample_bonds.csv");
        partHeaders.setContentType(MediaType.TEXT_PLAIN);
        ByteArrayResource resource = new ByteArrayResource(sample) {
            @Override
            public String getFilename() {
                return "sample_bonds.csv";
            }
        };
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new HttpEntity<>(resource, partHeaders));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        ResponseEntity<byte[]> response = restTemplate.exchange(
                "/api/v1/batch",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                byte[].class);

        assertEquals(200, response.getStatusCode().value());
        assertArrayEquals(expected, response.getBody());
    }

    private static BondDto promptFourBond() {
        return new BondDto(
                "PROMPT-4", "USD", new BigDecimal("100000"), new BigDecimal("0.08"), 2,
                LocalDate.of(2025, 3, 15), LocalDate.of(2025, 9, 15),
                LocalDate.of(2030, 3, 15), "ACT_ACT_ICMA", "FIXED_PER_PERIOD",
                "PERIODIC_COUPON_YIELD_STREET", "UNADJUSTED", "TEST", false,
                new BigDecimal("100"));
    }

    private static void assertDecimalEquals(BigDecimal expected, String actual) {
        assertEquals(
                0,
                expected.setScale(10, RoundingMode.HALF_EVEN)
                        .compareTo(new BigDecimal(actual)));
    }

    private static DemandObservationDto observation(String id, String price, String quantity) {
        return new DemandObservationDto(
                id,
                new BigDecimal(price),
                null,
                new BigDecimal(quantity),
                id,
                "TEST");
    }
}
