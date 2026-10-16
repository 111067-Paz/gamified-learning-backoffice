package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("DecimalValidationStrategy Tests")
class DecimalValidationStrategyTest {

    private DecimalValidationStrategy strategy;

    @BeforeEach
    void setUp() {
        strategy = new DecimalValidationStrategy();
    }

    @Test
    @DisplayName("supports should return true for DECIMAL")
    void supports_decimalType_returnsTrue() {
        // GIVEN / WHEN / THEN
        assertTrue(strategy.supports("DECIMAL"));
        assertTrue(strategy.supports("decimal"));
        assertFalse(strategy.supports("INTEGER"));
    }

    @Test
    @DisplayName("validate should accept valid decimal numbers")
    void validate_validDecimal_accepts() {
        // GIVEN
        String key = "test.decimal";

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, 12.34, null));
        assertDoesNotThrow(() -> strategy.validate(key, new BigDecimal("99.99"), null));
        assertDoesNotThrow(() -> strategy.validate(key, "50.5", null));
    }

    @Test
    @DisplayName("validate should reject null")
    void validate_nullValue_throwsException() {
        // GIVEN
        String key = "test.decimal";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, null, null)
        );

        // THEN
        assertEquals("Parameter value cannot be null for test.decimal", ex.getMessage());
    }

    @Test
    @DisplayName("validate should enforce minimum decimal boundary")
    void validate_belowMin_throwsException() {
        // GIVEN
        String key = "test.decimal";
        Map<String, Object> rules = Map.of("min", 10.0);

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, 9.99, rules)
        );

        // THEN
        assertEquals("Value for test.decimal must be greater than or equal to 10.0", ex.getMessage());
    }

    @Test
    @DisplayName("validate should enforce maximum decimal boundary")
    void validate_aboveMax_throwsException() {
        // GIVEN
        String key = "test.decimal";
        Map<String, Object> rules = Map.of("max", 100.0);

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, 100.01, rules)
        );

        // THEN
        assertEquals("Value for test.decimal must be less than or equal to 100.0", ex.getMessage());
    }

    @Test
    @DisplayName("validate should enforce decimal scale limit")
    void validate_scaleExceeded_throwsException() {
        // GIVEN
        String key = "test.decimal";
        Map<String, Object> rules = Map.of("scale", 2);

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, new BigDecimal("1.234"), rules)
        );

        // THEN
        assertEquals("Value for test.decimal must not exceed 2 decimal places", ex.getMessage());
    }

    @Test
    @DisplayName("validate should reject invalid non-numeric string")
    void validate_invalidString_throwsException() {
        // GIVEN
        String key = "test.decimal";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, "invalid_num", null)
        );

        // THEN
        assertTrue(ex.getMessage().contains("must be a valid decimal number"));
    }
}
