package com.mka.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;

@Slf4j
@Component
public class ProductionSecurityValidator implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    public static final String DEFAULT_DEV_JWT_SECRET =
            "1234567890123456789012345678901234567890123456789012345678901234";

    private final Environment environment;

    public ProductionSecurityValidator() {
        this.environment = null;
    }

    public ProductionSecurityValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        Environment env = applicationContext.getEnvironment();
        boolean isProd = Arrays.asList(env.getActiveProfiles()).contains("prod");
        if (isProd) {
            validateEnvironment(env);
        }
    }

    public void validateProdSecurity() {
        if (this.environment != null) {
            validateEnvironment(this.environment);
        }
    }

    public static void validateEnvironment(Environment env) {
        log.info("Validating production environment configuration...");

        // 1. Validate spring.datasource.password
        String dbPassword = resolveProperty(env, "spring.datasource.password", "SPRING_DATASOURCE_PASSWORD");
        validateSecret("spring.datasource.password", dbPassword, false);

        // 2. Validate jwt.secret
        String jwtSecret = resolveProperty(env, "jwt.secret", "JWT_SECRET");
        validateSecret("jwt.secret", jwtSecret, true);

        // 3. Validate spring.mail.password
        String mailPassword = resolveProperty(env, "spring.mail.password", "SPRING_MAIL_PASSWORD");
        validateSecret("spring.mail.password", mailPassword, false);

        log.info("Production security configuration validated successfully.");
    }

    private static String resolveProperty(Environment env, String key, String envFallbackKey) {
        String val = env.getProperty(key);
        if (val == null || val.trim().isEmpty()) {
            val = env.getProperty(envFallbackKey);
        }
        return val;
    }

    private static void validateSecret(String propertyName, String value, boolean isJwt) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException(
                    "FATAL SECURITY VIOLATION: Production profile ('prod') requires a non-blank " + propertyName +
                    ". Application refused to start to prevent credential compromise.");
        }

        String trimmed = value.trim();

        if ("Root".equalsIgnoreCase(trimmed)) {
            throw new IllegalStateException(
                    "FATAL SECURITY VIOLATION: Production profile ('prod') requires a secure, non-default " + propertyName +
                    " (cannot be 'Root'). Application refused to start to prevent credential compromise.");
        }

        if (trimmed.toUpperCase(Locale.ROOT).startsWith("PUT_")) {
            throw new IllegalStateException(
                    "FATAL SECURITY VIOLATION: Production profile ('prod') detected placeholder value for " + propertyName +
                    " starting with 'PUT_'. Application refused to start.");
        }

        if (isJwt) {
            if (DEFAULT_DEV_JWT_SECRET.equals(trimmed)) {
                throw new IllegalStateException(
                        "FATAL SECURITY VIOLATION: Production profile ('prod') requires a secure, unique " + propertyName +
                        " (cannot be the default dev JWT key). Application refused to start with insecure default secret.");
            }
            if (trimmed.length() < 64) {
                throw new IllegalStateException(
                        "FATAL SECURITY VIOLATION: Production profile ('prod') requires a " + propertyName +
                        " of at least 64 characters (256 bits). Found length: " + trimmed.length() +
                        ". Application refused to start.");
            }
        }
    }
}
