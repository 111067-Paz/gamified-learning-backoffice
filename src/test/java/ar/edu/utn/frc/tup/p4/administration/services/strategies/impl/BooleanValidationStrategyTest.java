package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("BooleanValidationStrategy Tests")
class BooleanValidationStrategyTest {

    private BooleanValidationStrategy strategy;

    @BeforeEach
    void setUp() {
        strategy = new BooleanValidationStrategy();
    }

    @Test
    @DisplayName("supports should return true for BOOLEAN")
    void supports_booleanType_returnsTrue() {
        // GIVEN / WHEN / THEN
        assertTrue(strategy.supports("BOOLEAN"));
        assertTrue(strategy.supports("boolean"));
        assertFalse(strategy.supports("STRING"));
    }

    @Test
    @DisplayName("validate should accept boolean literals")
    void validate_booleanLiterals_accepts() {
        // GIVEN
        String key = "test.bool";

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, true, null));
        assertDoesNotThrow(() -> strategy.validate(key, false, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "TRUE", "false", "FALSE", " true "})
    @DisplayName("validate should accept boolean string representations")
    void validate_booleanStrings_accepts(String value) {
        // GIVEN
        String key = "test.bool";

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, value, null));
    }

    @Test
    @DisplayName("validate should reject null")
    void validate_nullValue_throwsException() {
        // GIVEN
        String key = "test.bool";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, null, null)
        );

        // THEN
        assertEquals("Parameter value cannot be null for test.bool", ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"yes", "no", "1", "0", "maybe"})
    @DisplayName("validate should reject invalid boolean strings")
    void validate_invalidStrings_throwsException(String invalid) {
        // GIVEN
        String key = "test.bool";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, invalid, null)
        );

        // THEN
        assertTrue(ex.getMessage().contains("must be a boolean (true/false)"));
    }

    @Test
    @DisplayName("validate should reject non-boolean object")
    void validate_nonBooleanObject_throwsException() {
        // GIVEN
        String key = "test.bool";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, 123, null)
        );

        // THEN
        assertTrue(ex.getMessage().contains("must be a boolean, got: Integer"));
    }
}
