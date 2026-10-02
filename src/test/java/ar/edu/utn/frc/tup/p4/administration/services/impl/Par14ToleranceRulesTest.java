package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks the PAR-14 tolerance rule extracted to {@link Par14ToleranceRules} (US-01 CA4).
 */
class Par14ToleranceRulesTest {

    @Test
    @DisplayName("PAR-14 tolerance accepts valid average and dimension (Skill Hub)")
    void validate_acceptsValidAverageDimension() {
        // WHEN / THEN
        assertDoesNotThrow(() -> Par14ToleranceRules.validate("PAR-14", Map.of("average", 5, "dimension", 10)));
    }

    @Test
    @DisplayName("PAR-14 rejects missing, non-numeric fields and out-of-range values")
    void validate_rejectsInvalidTolerance() {
        // GIVEN
        String expected = "Value for PAR-14 must satisfy 0 < average <= dimension <= 100";

        // WHEN / THEN
        InvalidParameterValueException missing = assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("dimension", 10)));
        assertEquals("Value for PAR-14 is missing field 'average'", missing.getMessage());

        assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("average", "5", "dimension", 10)));
        assertEquals(expected, assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("average", 5, "dimension", 3))).getMessage());
        assertEquals(expected, assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("average", 0, "dimension", 10))).getMessage());
    }
}
