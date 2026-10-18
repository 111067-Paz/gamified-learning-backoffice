package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ValidationErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("IntegerValidationStrategy Tests")
class IntegerValidationStrategyTest {

    private IntegerValidationStrategy strategy;

    @BeforeEach
    void setUp() {
        strategy = new IntegerValidationStrategy();
    }

    @Test
    @DisplayName("supports should return true for INTEGER (case insensitive)")
    void supports_integerType_returnsTrue() {
        // GIVEN / WHEN / THEN
        assertTrue(strategy.supports("INTEGER"));
        assertTrue(strategy.supports("integer"));
        assertFalse(strategy.supports("DECIMAL"));
        assertFalse(strategy.supports("STRING"));
    }

    @Test
    @DisplayName("validate should accept valid whole integer numbers without rules")
    void validate_validIntegerWithoutRules_accepts() {
        // GIVEN
        String key = "test.param";
        int value = 42;

        // WHEN
        ValidationResult result = strategy.validate(key, value, null);

        // THEN
        assertTrue(result.isValid());
        assertTrue(result.getErrors().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"10", " 25 ", "-5"})
    @DisplayName("validate should reject integer string representations")
    void validate_integerString_rejects(String stringValue) {
        // GIVEN
        String key = "test.param";

        // WHEN
        ValidationResult result = strategy.validate(key, stringValue, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.WRONG_TYPE, result.getErrors().get(0).getCode());
    }

    @Test
    @DisplayName("validate should reject null value")
    void validate_nullValue_returnsInvalid() {
        // GIVEN
        String key = "test.param";

        // WHEN
        ValidationResult result = strategy.validate(key, null, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.EMPTY_VALUE, result.getErrors().get(0).getCode());
        assertEquals("Parameter value cannot be null for test.param", result.getErrors().get(0).getMessage());
    }

    @Test
    @DisplayName("validate should reject floating point numbers with decimal part")
    void validate_decimalNumber_returnsInvalid() {
        // GIVEN
        String key = "test.param";
        double value = 12.34;

        // WHEN
        ValidationResult result = strategy.validate(key, value, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.NOT_WHOLE_NUMBER, result.getErrors().get(0).getCode());
        assertTrue(result.getErrors().get(0).getMessage().contains("must be a whole integer number"));
    }

    @Test
    @DisplayName("validate should reject non-numeric string")
    void validate_nonNumericString_returnsInvalid() {
        // GIVEN
        String key = "test.param";
        String value = "abc";

        // WHEN
        ValidationResult result = strategy.validate(key, value, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.WRONG_TYPE, result.getErrors().get(0).getCode());
        assertTrue(result.getErrors().get(0).getMessage().contains("must be an integer number, got: String"));
    }

    @Test
    @DisplayName("validate should enforce minimum boundary")
    void validate_valueBelowMin_returnsInvalid() {
        // GIVEN
        String key = "test.min";
        long value = 0L;
        Map<String, Object> rules = Map.of("min", 1L);

        // WHEN
        ValidationResult result = strategy.validate(key, value, rules);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.OUT_OF_RANGE, result.getErrors().get(0).getCode());
        assertEquals("Value for test.min must be greater than or equal to 1", result.getErrors().get(0).getMessage());
    }

    @Test
    @DisplayName("validate should accept value equal to minimum boundary")
    void validate_valueEqualToMin_accepts() {
        // GIVEN
        String key = "test.min";
        long value = 1L;
        Map<String, Object> rules = Map.of("min", 1L);

        // WHEN
        ValidationResult result = strategy.validate(key, value, rules);

        // THEN
        assertTrue(result.isValid());
        assertTrue(result.getErrors().isEmpty());
    }

    @Test
    @DisplayName("validate should enforce maximum boundary")
    void validate_valueAboveMax_returnsInvalid() {
        // GIVEN
        String key = "test.max";
        long value = 101L;
        Map<String, Object> rules = Map.of("max", 100L);

        // WHEN
        ValidationResult result = strategy.validate(key, value, rules);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.OUT_OF_RANGE, result.getErrors().get(0).getCode());
        assertEquals("Value for test.max must be less than or equal to 100", result.getErrors().get(0).getMessage());
    }

    @Test
    @DisplayName("validate should accept value equal to maximum boundary")
    void validate_valueEqualToMax_accepts() {
        // GIVEN
        String key = "test.max";
        long value = 100L;
        Map<String, Object> rules = Map.of("max", 100L);

        // WHEN
        ValidationResult result = strategy.validate(key, value, rules);

        // THEN
        assertTrue(result.isValid());
        assertTrue(result.getErrors().isEmpty());
    }

    @Test
    @DisplayName("validate should reject unsupported object type")
    void validate_unsupportedObjectType_returnsInvalid() {
        // GIVEN
        String key = "test.param";
        Object value = Boolean.TRUE;

        // WHEN
        ValidationResult result = strategy.validate(key, value, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(ValidationErrorCode.WRONG_TYPE, result.getErrors().get(0).getCode());
    }
}

