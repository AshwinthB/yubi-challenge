package com.yubi.bondengine.config;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.BatchRunConfig;
import com.yubi.bondengine.batch.BatchProcessingConfig;
import com.yubi.bondengine.batch.PricingBatchProcessor;
import com.yubi.bondengine.calendar.BusinessCalendarProvider;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.MarketQuote;
import com.yubi.bondengine.marketdata.MarketDataCsvParser;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.marketdata.MarketDataConfig;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import com.yubi.bondengine.validation.ValidationService;
import com.yubi.bondengine.app.BatchExecutionService;
import com.yubi.bondengine.api.mapper.ApiMapper;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration(proxyBeanMethods = false)
public class EngineConfiguration {
    @Bean
    public ApiMapper apiMapper() {
        return new ApiMapper();
    }

    @Bean
    public EngineConfig engineConfig(EngineProperties properties) {
        return properties.toCoreConfig();
    }

    @Bean
    public MarketDataConfig marketDataConfig(EngineProperties properties) {
        return properties.toMarketDataConfig();
    }

    @Bean
    public BatchRunConfig batchRunConfig(EngineProperties properties) {
        return properties.toBatchRunConfig();
    }

    @Bean
    public BatchProcessingConfig batchProcessingConfig(EngineProperties properties) {
        return properties.toBatchProcessingConfig();
    }

    @Bean
    public ValidationService validationService() {
        return new ValidationService();
    }

    @Bean
    public DayCountRegistry dayCountRegistry() {
        return new DayCountRegistry();
    }

    @Bean
    public BusinessCalendarProvider businessCalendarProvider() throws IOException {
        return BusinessCalendarProvider.load(Path.of("data", "holidays.csv"));
    }

    @Bean
    public PricingEngineFacade pricingEngine(
            EngineConfig config,
            DayCountRegistry dayCountRegistry,
            BusinessCalendarProvider calendarProvider) {
        return new PricingEngineFacade(config, dayCountRegistry, calendarProvider::resolve);
    }

    @Bean
    public MarketDataSnapshot marketDataSnapshot(
            BatchRunConfig runConfig, MarketDataConfig marketDataConfig) throws IOException {
        try (Reader reader = Files.newBufferedReader(runConfig.marketInput())) {
            return new MarketDataSnapshot(
                    new MarketDataCsvParser().parse(reader), marketDataConfig);
        }
    }

    @Bean
    public PricingBatchProcessor pricingBatchProcessor(
            ValidationService validationService,
            PricingEngineFacade pricingEngine,
            MarketDataSnapshot marketDataSnapshot,
            BatchProcessingConfig batchProcessingConfig) {
        return new PricingBatchProcessor(
                validationService, pricingEngine, marketDataSnapshot, batchProcessingConfig);
    }

    @Bean
    public BatchExecutionService batchExecutionService(
            BatchRunConfig runConfig,
            MarketDataSnapshot marketDataSnapshot,
            PricingBatchProcessor pricingBatchProcessor,
            PricingEngineFacade pricingEngine,
            ValidationService validationService,
            ObjectMapper objectMapper) {
        return new BatchExecutionService(
                runConfig,
                marketDataSnapshot,
                pricingBatchProcessor,
                pricingEngine,
                validationService,
                objectMapper);
    }

    @Bean
    public ObjectMapper objectMapper() {
        SimpleModule decimalModule = new SimpleModule();
        decimalModule.addSerializer(BigDecimal.class, new JsonSerializer<>() {
            @Override
            public void serialize(
                    BigDecimal value, JsonGenerator generator, SerializerProvider serializers)
                    throws IOException {
                generator.writeString(value.setScale(10, RoundingMode.HALF_EVEN).toPlainString());
            }
        });
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .registerModule(decimalModule)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    }
}
