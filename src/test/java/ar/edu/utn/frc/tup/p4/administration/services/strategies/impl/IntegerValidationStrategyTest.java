package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, value, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"10", " 25 ", "-5"})
    @DisplayName("validate should accept integer string representations")
    void validate_integerString_accepts(String stringValue) {
        // GIVEN
        String key = "test.param";

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, stringValue, null));
    }

    @Test
    @DisplayName("validate should reject null value")
    void validate_nullValue_throwsException() {
        // GIVEN
        String key = "test.param";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, null, null)
        );

        // THEN
        assertEquals("Parameter value cannot be null for test.param", ex.getMessage());
    }

    @Test
    @DisplayName("validate should reject floating point numbers with decimal part")
    void validate_decimalNumber_throwsException() {
        // GIVEN
        String key = "test.param";
        double value = 12.34;

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, value, null)
        );

        // THEN
        assertTrue(ex.getMessage().contains("must be a whole integer number"));
    }

    @Test
    @DisplayName("validate should reject non-numeric string")
    void validate_nonNumericString_throwsException() {
        // GIVEN
        String key = "test.param";
        String value = "abc";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, value, null)
        );

        // THEN
        assertTrue(ex.getMessage().contains("must be an integer, got string"));
    }

    @Test
    @DisplayName("validate should enforce minimum boundary")
    void validate_valueBelowMin_throwsException() {
        // GIVEN
        String key = "test.min";
        long value = 0L;
        Map<String, Object> rules = Map.of("min", 1L);

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, value, rules)
        );

        // THEN
        assertEquals("Value for test.min must be greater than or equal to 1", ex.getMessage());
    }

    @Test
    @DisplayName("validate should accept value equal to minimum boundary")
    void validate_valueEqualToMin_accepts() {
        // GIVEN
        String key = "test.min";
        long value = 1L;
        Map<String, Object> rules = Map.of("min", 1L);

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, value, rules));
    }

    @Test
    @DisplayName("validate should enforce maximum boundary")
    void validate_valueAboveMax_throwsException() {
        // GIVEN
        String key = "test.max";
        long value = 101L;
        Map<String, Object> rules = Map.of("max", 100L);

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, value, rules)
        );

        // THEN
        assertEquals("Value for test.max must be less than or equal to 100", ex.getMessage());
    }

    @Test
    @DisplayName("validate should accept value equal to maximum boundary")
    void validate_valueEqualToMax_accepts() {
        // GIVEN
        String key = "test.max";
        long value = 100L;
        Map<String, Object> rules = Map.of("max", 100L);

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, value, rules));
    }
}
