package com.mka.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("prod")
public class ProductionSecurityValidator {

    private static final String DEFAULT_DEV_JWT_SECRET =
            "1234567890123456789012345678901234567890123456789012345678901234";

    private final Environment environment;

    public ProductionSecurityValidator(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    public void validateProdSecurity() {
        log.info("Validating production environment configuration...");

        String dbPassword = environment.getProperty("SPRING_DATASOURCE_PASSWORD");
        if (dbPassword == null || dbPassword.trim().isEmpty()) {
            dbPassword = environment.getProperty("spring.datasource.password");
        }
        if (dbPassword == null || dbPassword.trim().isEmpty() || "Root".equalsIgnoreCase(dbPassword.trim())) {
            throw new IllegalStateException(
                    "FATAL SECURITY VIOLATION: Production profile ('prod') requires a secure, non-default SPRING_DATASOURCE_PASSWORD. " +
                    "Application refused to start to prevent credential compromise.");
        }

        String jwtSecret = environment.getProperty("JWT_SECRET");
        if (jwtSecret == null || jwtSecret.trim().isEmpty()) {
            jwtSecret = environment.getProperty("jwt.secret");
        }
        if (jwtSecret == null || jwtSecret.trim().isEmpty() || DEFAULT_DEV_JWT_SECRET.equals(jwtSecret.trim())) {
            throw new IllegalStateException(
                    "FATAL SECURITY VIOLATION: Production profile ('prod') requires a strong, unique JWT_SECRET environment variable. " +
                    "Application refused to start with insecure default secret.");
        }

        log.info("Production security configuration validated successfully.");
    }
}
