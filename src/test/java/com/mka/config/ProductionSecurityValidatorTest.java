package com.mka.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class ProductionSecurityValidatorTest {

    @Test
    void validateProdSecurity_MissingDbPassword_ThrowsIllegalStateException() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("JWT_SECRET", "super-secure-production-jwt-secret-key-at-least-256-bits-long!");
        // SPRING_DATASOURCE_PASSWORD is not set

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("SPRING_DATASOURCE_PASSWORD"));
    }

    @Test
    void validateProdSecurity_DefaultDbPassword_ThrowsIllegalStateException() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("SPRING_DATASOURCE_PASSWORD", "Root");
        env.setProperty("JWT_SECRET", "super-secure-production-jwt-secret-key-at-least-256-bits-long!");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("SPRING_DATASOURCE_PASSWORD"));
    }

    @Test
    void validateProdSecurity_MissingJwtSecret_ThrowsIllegalStateException() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("SPRING_DATASOURCE_PASSWORD", "ComplexProductionPass99#!");
        // JWT_SECRET is not set

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("JWT_SECRET"));
    }

    @Test
    void validateProdSecurity_DefaultDevJwtSecret_ThrowsIllegalStateException() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("SPRING_DATASOURCE_PASSWORD", "ComplexProductionPass99#!");
        env.setProperty("JWT_SECRET", "1234567890123456789012345678901234567890123456789012345678901234");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("JWT_SECRET"));
    }

    @Test
    void validateProdSecurity_ValidCredentials_Passes() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("SPRING_DATASOURCE_PASSWORD", "ComplexProductionPass99#!");
        env.setProperty("JWT_SECRET", "super-secure-production-jwt-secret-key-at-least-256-bits-long!");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        assertDoesNotThrow(validator::validateProdSecurity);
    }
}
