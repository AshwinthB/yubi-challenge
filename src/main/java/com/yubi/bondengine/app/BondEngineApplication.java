package com.yubi.bondengine.app;

import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.config.EngineProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import com.yubi.bondengine.marketdata.MarketDataFormatException;
import com.yubi.bondengine.io.CsvFormatException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.util.Properties;

@SpringBootApplication(scanBasePackages = "com.yubi.bondengine")
@EnableConfigurationProperties(EngineProperties.class)
public class BondEngineApplication {
    private static final String MODE_PROPERTY = "bond-engine.mode";

    public static void main(String[] args) {
        String[] launchArguments;
        try {
            launchArguments = BatchCliArguments.normalize(args);
        } catch (RuntimeException exception) {
            System.err.println("Fatal command-line error: " + exception.getMessage());
            System.exit(2);
            return;
        }
        String mode;
        try {
            mode = configuredMode(launchArguments);
        } catch (RuntimeException exception) {
            System.err.println("Fatal configuration error: " + exception.getMessage());
            System.exit(2);
            return;
        }
        if (!ExecutionMode.BATCH.name().equalsIgnoreCase(mode)
                && !ExecutionMode.SERVER.name().equalsIgnoreCase(mode)) {
            System.err.println("Fatal configuration error: unsupported bond-engine.mode " + mode);
            System.exit(2);
            return;
        }
        try {
            SpringApplication application = new SpringApplication(BondEngineApplication.class);
            if (ExecutionMode.BATCH.name().equalsIgnoreCase(mode)) {
                application.setWebApplicationType(WebApplicationType.NONE);
            }

            ConfigurableApplicationContext context = application.run(launchArguments);
            if (ExecutionMode.BATCH.name().equalsIgnoreCase(mode)) {
                int exitCode = SpringApplication.exit(context);
                System.exit(exitCode);
            }
        } catch (RuntimeException exception) {
            System.err.println((ExecutionMode.BATCH.name().equalsIgnoreCase(mode)
                    && isFatalConfiguration(exception)
                    ? "Fatal configuration error: "
                    : "Application startup failed: ") + exception.getMessage());
            System.exit(isFatalConfiguration(exception) ? 2 : 1);
        }
    }

    private static boolean isFatalConfiguration(Throwable exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConfigurationPropertiesBindException
                    || cause instanceof BindException
                    || cause instanceof IllegalArgumentException
                    || cause instanceof java.io.IOException
                    || cause instanceof MarketDataFormatException
                    || cause instanceof CsvFormatException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private static String configuredMode(String[] args) {
        for (int index = args.length - 1; index >= 0; index--) {
            String prefix = "--" + MODE_PROPERTY + "=";
            if (args[index].startsWith(prefix)) {
                return args[index].substring(prefix.length());
            }
        }

        String systemProperty = System.getProperty(MODE_PROPERTY);
        if (systemProperty != null) {
            return systemProperty;
        }

        String environmentVariable = System.getenv("BOND_ENGINE_MODE");
        if (environmentVariable != null) {
            return environmentVariable;
        }

        try {
            Properties properties = PropertiesLoaderUtils.loadProperties(
                    new ClassPathResource("application.properties"));
            return properties.getProperty(MODE_PROPERTY, ExecutionMode.BATCH.name());
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to load application.properties", exception);
        }
    }
}
