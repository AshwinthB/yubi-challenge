package com.yubi.bondengine.api;

import com.yubi.bondengine.api.dto.ApiErrorsDto;
import com.yubi.bondengine.api.dto.ApiFieldErrorDto;
import com.yubi.bondengine.api.dto.BondDto;
import com.yubi.bondengine.api.dto.CashFlowsRequestDto;
import com.yubi.bondengine.api.dto.CashFlowsResponseDto;
import com.yubi.bondengine.api.dto.ConventionsResponseDto;
import com.yubi.bondengine.api.dto.ElasticityRequestDto;
import com.yubi.bondengine.api.dto.ElasticityResponseDto;
import com.yubi.bondengine.api.dto.PriceRequestDto;
import com.yubi.bondengine.api.dto.YieldRequestDto;
import com.yubi.bondengine.api.mapper.ApiMapper;
import com.yubi.bondengine.batch.BatchRunConfig;
import com.yubi.bondengine.batch.BatchPricingResult;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CashFlow;
import com.yubi.bondengine.domain.DemandObservation;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.domain.ValidationResult;
import com.yubi.bondengine.elasticity.ElasticityRegressionStatus;
import com.yubi.bondengine.elasticity.LogLogOls;
import com.yubi.bondengine.elasticity.LogLogOlsResult;
import com.yubi.bondengine.io.CsvFormatException;
import com.yubi.bondengine.io.PricingResultsCsvWriter;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import com.yubi.bondengine.validation.ValidationService;
import com.yubi.bondengine.yieldsolver.YieldResult;
import com.yubi.bondengine.yieldsolver.YieldSolveStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public final class FinancialController {
    private static final List<String> UNSUPPORTED_FEATURES = List.of(
            "IRREGULAR_STUBS",
            "EX_COUPON",
            "INDIAN_CONVENTION_PROFILES",
            "ONE_REMAINING_PERIOD_SIMPLE_INTEREST_PRICING");

    private final ApiMapper mapper;
    private final ValidationService validationService;
    private final PricingEngineFacade pricingEngine;
    private final MarketDataSnapshot marketDataSnapshot;
    private final BatchRunConfig batchRunConfig;
    private final com.yubi.bondengine.batch.PricingBatchProcessor pricingBatchProcessor;

    public FinancialController(
            ApiMapper mapper,
            ValidationService validationService,
            PricingEngineFacade pricingEngine,
            MarketDataSnapshot marketDataSnapshot,
            BatchRunConfig batchRunConfig,
            com.yubi.bondengine.batch.PricingBatchProcessor pricingBatchProcessor) {
        this.mapper = mapper;
        this.validationService = validationService;
        this.pricingEngine = pricingEngine;
        this.marketDataSnapshot = marketDataSnapshot;
        this.batchRunConfig = batchRunConfig;
        this.pricingBatchProcessor = pricingBatchProcessor;
    }

    @PostMapping("/price")
    public PricingResult price(@RequestBody PriceRequestDto dto) {
        Bond bond = mapper.toBond(dto.bond());
        KernelType kernel = mapper.kernel(dto.kernel(), batchRunConfig.kernel());
        PricingRequest request = new PricingRequest(
                bond,
                dto.settlementDate(),
                dto.yield(),
                dto.marketCleanPrice(),
                kernel);
        requireValid(validationService.validate(request, true));
        PricingResult result = pricingEngine.price(request, marketDataSnapshot);
        requireFinancialSuccess(result.status().name(), result.errorCode(), result.errorMessage());
        return result;
    }

    @PostMapping("/yield")
    public YieldResult solveYield(@RequestBody YieldRequestDto dto) {
        Bond bond = mapper.toBond(dto.bond());
        KernelType kernel = mapper.kernel(dto.kernel(), batchRunConfig.kernel());
        PricingRequest request = new PricingRequest(
                bond, dto.settlementDate(), null, dto.cleanPrice(), kernel);
        requireValid(validationService.validate(request));
        YieldResult result = pricingEngine.solve(request);
        if (result.status() != YieldSolveStatus.SUCCESS) {
            if (result.status() == YieldSolveStatus.INVALID_PRICE) {
                throw validationError(
                        "cleanPrice", "INVALID_PRICE", "Clean price must be positive");
            }
            throw new ApiFinancialException(
                    result.status().name(), "Yield solve failed: " + result.status());
        }
        return result;
    }

    @PostMapping("/cashflows")
    public CashFlowsResponseDto cashFlows(@RequestBody CashFlowsRequestDto dto) {
        Bond bond = mapper.toBond(dto.bond());
        ValidationResult validation = validationService.validateBondAndSettlement(
                bond, dto.settlementDate(), batchRunConfig.kernel());
        requireValid(validation);
        try {
            return mapper.cashFlows(pricingEngine.cashFlows(bond, dto.settlementDate()));
        } catch (com.yubi.bondengine.schedule.UnsupportedStubException exception) {
            throw new ApiFinancialException("UNSUPPORTED_STUB", exception.getMessage());
        }
    }

    @PostMapping(
            value = "/batch",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = "text/csv")
    public ResponseEntity<byte[]> batch(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw validationError("file", "MISSING_FIELD", "CSV upload is required");
        }
        try (var reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
            BatchPricingResult result = pricingBatchProcessor.process(
                    reader, batchRunConfig.kernel());
            byte[] csv = new PricingResultsCsvWriter().write(result.outputRows());
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                    .body(csv);
        } catch (CsvFormatException exception) {
            throw validationError("file", "CSV_FORMAT", exception.getMessage());
        } catch (IOException exception) {
            throw validationError("file", "CSV_READ_ERROR", "Unable to read uploaded CSV");
        }
    }

    @PostMapping("/elasticity")
    public ElasticityResponseDto elasticity(@RequestBody ElasticityRequestDto dto) {
        Bond bond = mapper.toBond(dto.bond());
        KernelType kernel = mapper.kernel(dto.kernel(), batchRunConfig.kernel());
        ValidationResult bondValidation = validationService.validateBondAndSettlement(
                bond, dto.settlementDate(), kernel);
        requireValid(bondValidation);

        List<DemandObservation> observations = mapper.observations(dto.observations());
        LogLogOlsResult model = new LogLogOls().fit(observations);
        if (model.status() != ElasticityRegressionStatus.SUCCESS) {
            throw validationError(
                    "observations", model.status().name(),
                    "Demand regression failed: " + model.status());
        }
        if (dto.candidateYields() == null || dto.candidateYields().isEmpty()) {
            throw validationError(
                    "candidateYields", "MISSING_FIELD", "At least one candidate yield is required");
        }

        List<com.yubi.bondengine.elasticity.DemandPipelineResult> candidates =
                new ArrayList<>(dto.candidateYields().size());
        for (BigDecimal candidateYield : dto.candidateYields()) {
            PricingRequest request = new PricingRequest(
                    bond, dto.settlementDate(), candidateYield, null, kernel);
            requireValid(validationService.validate(request));
            candidates.add(pricingEngine.evaluateDemand(
                    bond,
                    dto.settlementDate(),
                    candidateYield,
                    kernel,
                    model,
                    marketDataSnapshot.snapshotId()));
        }
        return mapper.elasticity(model, candidates);
    }

    @org.springframework.web.bind.annotation.GetMapping("/conventions")
    public ConventionsResponseDto conventions() {
        return new ConventionsResponseDto(
                java.util.Arrays.stream(com.yubi.bondengine.domain.DayCountBasis.values())
                        .map(Enum::name)
                        .toList(),
                java.util.Arrays.stream(com.yubi.bondengine.domain.CouponAmountPolicy.values())
                        .map(Enum::name)
                        .toList(),
                java.util.Arrays.stream(com.yubi.bondengine.domain.BusinessDayConvention.values())
                        .map(Enum::name)
                        .toList(),
                List.of(0, 1, 2, 4),
                UNSUPPORTED_FEATURES);
    }

    private static void requireValid(ValidationResult result) {
        if (result.valid()) {
            return;
        }
        ValidationError stub = result.errors().stream()
                .filter(error -> error.code().name().equals("UNSUPPORTED_STUB"))
                .findFirst()
                .orElse(null);
        if (stub != null) {
            throw new ApiFinancialException(stub.code().name(), stub.message());
        }
        throw new ApiRequestException(result.errors().stream()
                .map(error -> new ApiFieldErrorDto(
                        error.field(), error.code().name(), error.message()))
                .toList());
    }

    private static void requireFinancialSuccess(String status, String code, String message) {
        if ("SUCCESS".equals(status)) {
            return;
        }
        if (code == null) {
            throw new ApiFinancialException("PRICING_FAILED", "Pricing failed");
        }
        throw new ApiFinancialException(code, message == null ? "Pricing failed" : message);
    }

    private static ApiRequestException validationError(
            String field, String code, String message) {
        return new ApiRequestException(
                List.of(new ApiFieldErrorDto(field, code, message)));
    }
}
