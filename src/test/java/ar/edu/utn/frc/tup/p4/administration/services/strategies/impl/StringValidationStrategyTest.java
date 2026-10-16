package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("StringValidationStrategy Tests")
class StringValidationStrategyTest {

    private StringValidationStrategy strategy;

    @BeforeEach
    void setUp() {
        strategy = new StringValidationStrategy();
    }

    @Test
    @DisplayName("supports should return true for STRING")
    void supports_stringType_returnsTrue() {
        // GIVEN / WHEN / THEN
        assertTrue(strategy.supports("STRING"));
        assertTrue(strategy.supports("string"));
        assertFalse(strategy.supports("INTEGER"));
    }

    @Test
    @DisplayName("validate should accept non-blank strings without rules")
    void validate_validString_accepts() {
        // GIVEN
        String key = "test.string";

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, "Hello World", null));
    }

    @Test
    @DisplayName("validate should reject null")
    void validate_nullValue_throwsException() {
        // GIVEN
        String key = "test.string";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, null, null)
        );

        // THEN
        assertEquals("Parameter value cannot be null for test.string", ex.getMessage());
    }

    @Test
    @DisplayName("validate should reject blank strings by default")
    void validate_blankString_throwsException() {
        // GIVEN
        String key = "test.string";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, "   ", null)
        );

        // THEN
        assertEquals("Value for test.string must be a non-blank string", ex.getMessage());
    }

    @Test
    @DisplayName("validate should accept blank strings when allow_blank is true")
    void validate_blankStringAllowed_accepts() {
        // GIVEN
        String key = "test.string";
        Map<String, Object> rules = Map.of("allow_blank", true);

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, "  ", rules));
    }

    @Test
    @DisplayName("validate should enforce minimum length")
    void validate_tooShort_throwsException() {
        // GIVEN
        String key = "test.string";
        Map<String, Object> rules = Map.of("min_length", 5);

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, "abc", rules)
        );

        // THEN
        assertEquals("Value for test.string must have at least 5 characters", ex.getMessage());
    }

    @Test
    @DisplayName("validate should enforce maximum length")
    void validate_tooLong_throwsException() {
        // GIVEN
        String key = "test.string";
        Map<String, Object> rules = Map.of("max_length", 3);

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, "abcd", rules)
        );

        // THEN
        assertEquals("Value for test.string must not exceed 3 characters", ex.getMessage());
    }

    @Test
    @DisplayName("validate should enforce regex pattern")
    void validate_patternMismatch_throwsException() {
        // GIVEN
        String key = "test.string";
        Map<String, Object> rules = Map.of("pattern", "^[A-Z]{3}$");

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, "ab1", rules)
        );

        // THEN
        assertTrue(ex.getMessage().contains("does not match required pattern"));
    }

    @Test
    @DisplayName("validate should accept matching regex pattern")
    void validate_patternMatch_accepts() {
        // GIVEN
        String key = "test.string";
        Map<String, Object> rules = Map.of("pattern", "^[A-Z]{3}$");

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, "ABC", rules));
    }
}
