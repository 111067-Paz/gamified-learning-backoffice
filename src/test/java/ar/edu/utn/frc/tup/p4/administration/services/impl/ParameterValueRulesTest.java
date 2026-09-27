package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the value rules extracted from GlobalParameterServiceImpl (US-01 CA4).
 */
class ParameterValueRulesTest {

    @Test
    @DisplayName("A null value is rejected for any key")
    void validate_nullValue_isRejected() {
        // WHEN / THEN
        InvalidParameterValueException ex = assertThrows(InvalidParameterValueException.class,
                () -> ParameterValueRules.validate("PAR-99", null));
        assertTrue(ex.getMessage().contains("cannot be null"));
    }

    @ParameterizedTest(name = "{0} accepts {1} and {2}")
    @CsvSource({"PAR-20, 1, 168", "PAR-22, 1, 20", "PAR-23, 1, 120", "PAR-19, 0, 100"})
    @DisplayName("The candidate ranges accept both boundaries")
    void validate_candidateRangeBoundaries_areAccepted(String key, int min, int max) {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate(key, min));
        assertDoesNotThrow(() -> ParameterValueRules.validate(key, max));
    }

    @ParameterizedTest(name = "{0} rejects {1} and {2}")
    @CsvSource({"PAR-20, 0, 169", "PAR-22, 0, 21", "PAR-23, 0, 121", "PAR-19, -1, 101"})
    @DisplayName("The candidate ranges reject the values just outside")
    void validate_candidateRangeOutside_isRejected(String key, int below, int above) {
        // WHEN / THEN
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate(key, below));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate(key, above));
    }

    @Test
    @DisplayName("A whole-number rule rejects a decimal value")
    void validate_decimalOnIntegerRule_isRejected() {
        // WHEN / THEN
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-04", 50.5));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-13", 2.5));
    }

    @Test
    @DisplayName("A positive integer above the Java int range is rejected")
    void validate_positiveIntegerOverflow_isRejected() {
        // WHEN / THEN
        assertThrows(InvalidParameterValueException.class,
                () -> ParameterValueRules.validate("PAR-18", 2_147_483_648L));
    }

    @Test
    @DisplayName("PAR-15 needs a non-blank string")
    void validate_par15_needsNonBlankString() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-15", "monthly"));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-15", "  "));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-15", 30));
    }

    @Test
    @DisplayName("The level curve accepts a non-empty list or map and rejects anything else")
    void validate_levelCurve_acceptsNonEmptyListOrMap() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", List.of(100, 250)));
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", Map.of("level1", 0)));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-09", List.of()));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-09", Map.of()));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-09", "flat"));
    }

    @Test
    @DisplayName("A composite parameter needs a non-empty JSON object")
    void validate_mapStructure_needsNonEmptyObject() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-01", Map.of("easy", 100)));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-01", Map.of()));
        assertThrows(InvalidParameterValueException.class, () -> ParameterValueRules.validate("PAR-01", List.of(1)));
    }

    @Test
    @DisplayName("A numeric rule rejects a numeric string")
    void validate_numericStringOnNumericRule_isRejected() {
        // WHEN / THEN
        InvalidParameterValueException ex = assertThrows(InvalidParameterValueException.class,
                () -> ParameterValueRules.validate("PAR-23", "15"));
        assertTrue(ex.getMessage().contains("must be numeric"));
    }

    @Test
    @DisplayName("A key without a rule accepts any non-null value")
    void validate_keyWithoutRule_acceptsAnyValue() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-99", "anything"));
    }
}
