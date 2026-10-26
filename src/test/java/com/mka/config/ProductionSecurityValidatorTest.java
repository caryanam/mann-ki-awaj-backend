package com.mka.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class ProductionSecurityValidatorTest {

    private static final String VALID_DB_PASS = "ComplexProductionPass99#!";
    private static final String VALID_JWT_SECRET = "super-secure-production-jwt-secret-key-at-least-256-bits-long-random-string!";
    private static final String VALID_MAIL_PASS = "Kharadi@6006";

    private MockEnvironment createValidEnv() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("spring.datasource.password", VALID_DB_PASS);
        env.setProperty("jwt.secret", VALID_JWT_SECRET);
        env.setProperty("spring.mail.password", VALID_MAIL_PASS);
        return env;
    }

    @Test
    void validateProdSecurity_MissingDbPassword_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("spring.datasource.password", "");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("spring.datasource.password"));
    }

    @Test
    void validateProdSecurity_DefaultDbPasswordRoot_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("spring.datasource.password", "Root");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("Root"));
    }

    @Test
    void validateProdSecurity_PlaceholderDbPassword_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("spring.datasource.password", "PUT_SERVER_DB_PASSWORD");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("PUT_"));
    }

    @Test
    void validateProdSecurity_MissingJwtSecret_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("jwt.secret", "");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("jwt.secret"));
    }

    @Test
    void validateProdSecurity_DefaultDevJwtSecret_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("jwt.secret", ProductionSecurityValidator.DEFAULT_DEV_JWT_SECRET);

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("dev JWT key"));
    }

    @Test
    void validateProdSecurity_ShortJwtSecret_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("jwt.secret", "too-short-jwt-secret");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("at least 64 characters"));
    }

    @Test
    void validateProdSecurity_PlaceholderJwtSecret_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("jwt.secret", "PUT_SERVER_JWT_SECRET_AT_LEAST_64_CHARACTERS_LONG_PLACEHOLDER_STRING");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("PUT_"));
    }

    @Test
    void validateProdSecurity_MissingMailPassword_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("spring.mail.password", "");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("spring.mail.password"));
    }

    @Test
    void validateProdSecurity_DefaultMailPasswordRoot_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("spring.mail.password", "Root");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("Root"));
    }

    @Test
    void validateProdSecurity_PlaceholderMailPassword_ThrowsIllegalStateException() {
        MockEnvironment env = createValidEnv();
        env.setProperty("spring.mail.password", "PUT_SERVER_MAIL_PASSWORD");

        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProdSecurity);
        assertTrue(ex.getMessage().contains("PUT_"));
    }

    @Test
    void validateProdSecurity_ValidCredentials_Passes() {
        MockEnvironment env = createValidEnv();
        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);
        assertDoesNotThrow(validator::validateProdSecurity);
    }
}
