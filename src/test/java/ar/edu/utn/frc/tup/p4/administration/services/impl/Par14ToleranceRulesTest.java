package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks the PAR-14 tolerance rule extracted to {@link Par14ToleranceRules} (US-01 CA4).
 */
@Tag("unit")
@DisplayName("Par14ToleranceRules")
class Par14ToleranceRulesTest {

    @Test
    @DisplayName("PAR-14 tolerance accepts valid average and dimension (Skill Hub)")
    void validate_validAverageAndDimension_doesNotThrow() {
        // GIVEN a PAR-14 value with a valid average and dimension

        // WHEN the tolerance rule is applied

        // THEN it does not throw
        assertDoesNotThrow(() -> Par14ToleranceRules.validate("PAR-14", Map.of("average", 5, "dimension", 10)));
    }

    @Test
    @DisplayName("PAR-14 rejects missing, non-numeric fields and out-of-range values")
    void validate_invalidToleranceValues_throwsException() {
        // GIVEN a PAR-14 value with a missing field
        InvalidParameterValueException missing = assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("dimension", 10)));

        // THEN the missing field is reported
        assertEquals("Value for PAR-14 is missing field 'average'", missing.getMessage());

        // GIVEN a PAR-14 value with a non-numeric field
        InvalidParameterValueException nonNumeric = assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("average", "5", "dimension", 10)));

        // THEN the non-numeric field is reported
        assertEquals("Value fields for PAR-14 must be numeric", nonNumeric.getMessage());

        // GIVEN PAR-14 values out of the Skill Hub range
        String expected = "Value for PAR-14 must satisfy 0 < average <= dimension <= 100";

        // WHEN the tolerance rule is applied to each invalid value

        // THEN the range violation is reported
        assertEquals(expected, assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("average", 5, "dimension", 3))).getMessage());
        assertEquals(expected, assertThrows(InvalidParameterValueException.class,
                () -> Par14ToleranceRules.validate("PAR-14", Map.of("average", 0, "dimension", 10))).getMessage());
    }
}