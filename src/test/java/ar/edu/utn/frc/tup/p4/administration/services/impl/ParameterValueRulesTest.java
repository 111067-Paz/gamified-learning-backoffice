package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks the value rules extracted from GlobalParameterServiceImpl (US-01 CA4).
 * Every rejection asserts the exact message, which must stay the same as
 * before the extraction.
 */
@Tag("unit")
@DisplayName("ParameterValueRules")
class ParameterValueRulesTest {

    /**
     * Runs the call and asserts it fails with exactly this message.
     *
     * @param expectedMessage message the rule must produce
     * @param call validation that must fail
     */
    private static void assertRejected(String expectedMessage, Executable call) {
        InvalidParameterValueException ex = assertThrows(InvalidParameterValueException.class, call);
        assertEquals(expectedMessage, ex.getMessage());
    }

    @Test
    @DisplayName("A null value is rejected for any key")
    void validate_nullValue_isRejected() {
        // WHEN / THEN
        assertRejected("Parameter value cannot be null", () -> ParameterValueRules.validate("PAR-99", null));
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
    @CsvSource({"PAR-20, 0, 169, 168", "PAR-22, 0, 21, 20", "PAR-23, 0, 121, 120"})
    @DisplayName("The integer ranges reject the values just outside, naming the range")
    void validate_integerRangeOutside_isRejected(String key, int below, int above, int max) {
        // GIVEN
        String expected = "Value for " + key + " must be an integer between 1 and " + max;

        // WHEN / THEN
        assertRejected(expected, () -> ParameterValueRules.validate(key, below));
        assertRejected(expected, () -> ParameterValueRules.validate(key, above));
    }

    @ParameterizedTest(name = "PAR-19 rejects {0}")
    @ValueSource(ints = {-1, 101})
    @DisplayName("A percentage rejects the values just outside 0..100")
    void validate_percentageOutside_isRejected(int value) {
        // WHEN / THEN
        assertRejected("Value for PAR-19 must be an integer percentage between 0 and 100",
                () -> ParameterValueRules.validate("PAR-19", value));
    }

    @Test
    @DisplayName("A whole-number rule rejects a decimal value")
    void validate_decimalOnIntegerRule_isRejected() {
        // WHEN / THEN
        assertRejected("Value for PAR-04 must be an integer percentage between 0 and 100",
                () -> ParameterValueRules.validate("PAR-04", 50.5));
        assertRejected("Value for PAR-13 must be an integer greater than 0",
                () -> ParameterValueRules.validate("PAR-13", 2.5));
    }

    @Test
    @DisplayName("A positive integer accepts 1 and the Java int maximum")
    void validate_positiveIntegerBoundaries_areAccepted() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-13", 1));
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-13", Integer.MAX_VALUE));
    }

    @Test
    @DisplayName("A positive integer rejects zero")
    void validate_positiveIntegerZero_isRejected() {
        // WHEN / THEN
        assertRejected("Value for PAR-08 must be an integer greater than 0",
                () -> ParameterValueRules.validate("PAR-08", 0));
    }

    @Test
    @DisplayName("A positive integer above the Java int range is rejected")
    void validate_positiveIntegerOverflow_isRejected() {
        // WHEN / THEN
        assertRejected("Value for PAR-18 must be an integer greater than 0",
                () -> ParameterValueRules.validate("PAR-18", 2_147_483_648L));
    }

    @Test
    @DisplayName("PAR-15 needs a non-blank string")
    void validate_par15_needsNonBlankString() {
        // GIVEN
        String expected = "Value for PAR-15 must be a non-blank string";

        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-15", "monthly"));
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-15", "  "));
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-15", 30));
    }

    @Test
    @DisplayName("PAR-15 also rejects a value made only of Unicode spaces")
    void validate_par15UnicodeSpaces_isRejected() {
        // WHEN / THEN
        assertRejected("Value for PAR-15 must be a non-blank string",
                () -> ParameterValueRules.validate("PAR-15", "  "));
    }

    @Test
    @DisplayName("The level curve accepts a non-empty list or map")
    void validate_levelCurve_acceptsNonEmptyListOrMap() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", List.of(100, 250)));
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", Map.of("level1", 0)));
    }

    @Test
    @DisplayName("The level curve rejects an empty list or map and any other shape")
    void validate_levelCurve_rejectsEmptyOrOtherShapes() {
        // GIVEN
        String empty = "Level curve (PAR-09) cannot be empty";

        // WHEN / THEN
        assertRejected(empty, () -> ParameterValueRules.validate("PAR-09", List.of()));
        assertRejected(empty, () -> ParameterValueRules.validate("PAR-09", Map.of()));
        assertRejected("Level curve (PAR-09) format must be an array or map of levels",
                () -> ParameterValueRules.validate("PAR-09", "flat"));
    }

    @Test
    @DisplayName("A composite parameter needs a non-empty JSON object")
    void validate_mapStructure_needsNonEmptyObject() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-01", Map.of("easy", 100)));
        assertRejected("Value structure for PAR-01 cannot be empty",
                () -> ParameterValueRules.validate("PAR-01", Map.of()));
        assertRejected("Value format for PAR-01 must be a valid JSON object or map",
                () -> ParameterValueRules.validate("PAR-01", List.of(1)));
    }

    @Test
    @DisplayName("PAR-14 tolerance accepts valid average and dimension (Skill Hub)")
    void validate_par14_acceptsValidAverageDimension() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-14", Map.of("average", 5, "dimension", 10)));
    }

    @Test
    @DisplayName("PAR-14 rejects the old promedio key, missing or non-numeric fields, and average > dimension")
    void validate_par14_rejectsInvalidTolerance() {
        // GIVEN
        String expected = "Value for PAR-14 must satisfy 0 < average <= dimension <= 100";

        // WHEN / THEN
        assertRejected("Value for PAR-14 is missing field 'average'",
                () -> ParameterValueRules.validate("PAR-14", Map.of("dimension", 10)));
        assertRejected("Value fields for PAR-14 must be numeric",
                () -> ParameterValueRules.validate("PAR-14", Map.of("average", "5", "dimension", 10)));
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-14", Map.of("average", 5, "dimension", 3)));
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-14", Map.of("average", 0, "dimension", 10)));
    }

    @Test
    @DisplayName("PAR-12 lives accepts initialLives <= maxLives, including zero and the int boundary (Skill Hub)")
    void validate_par12_acceptsValidLives() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-12", Map.of("initialLives", 3, "maxLives", 3)));
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-12", Map.of("initialLives", 0, "maxLives", 5)));
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-12",
                Map.of("initialLives", 0, "maxLives", Integer.MAX_VALUE)));
    }

    @Test
    @DisplayName("PAR-12 lives rejects invalid values (negative, initial > max, non-integer, int overflow)")
    void validate_par12_rejectsInvalidLives() {
        // GIVEN
        String expected = "Value for PAR-12 must satisfy 0 <= initialLives <= maxLives (integers)";

        // WHEN / THEN
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-12", Map.of("initialLives", -1, "maxLives", 3)));
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-12", Map.of("initialLives", 4, "maxLives", 3)));
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-12", Map.of("initialLives", 2.5, "maxLives", 3)));
        assertRejected(expected, () -> ParameterValueRules.validate("PAR-12",
                Map.of("initialLives", 0, "maxLives", Integer.MAX_VALUE + 1L)));
        assertRejected("Value for PAR-12 is missing field 'maxLives'",
                () -> ParameterValueRules.validate("PAR-12", Map.of("initialLives", 3)));
    }

    @Test
    @DisplayName("PAR-06 and PAR-24 accept a positive integer")
    void validate_par06_par24_acceptPositiveInteger() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-06", 300));
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-24", 30));
        assertRejected("Value for PAR-06 must be an integer greater than 0",
                () -> ParameterValueRules.validate("PAR-06", 0));
    }

    @Test
    @DisplayName("A numeric rule rejects a numeric string")
    void validate_numericStringOnNumericRule_isRejected() {
        // WHEN / THEN
        assertRejected("Data type for PAR-23 must be numeric",
                () -> ParameterValueRules.validate("PAR-23", "15"));
    }

    @Test
    @DisplayName("A key without a rule accepts any non-null value")
    void validate_keyWithoutRule_acceptsAnyValue() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-99", "anything"));
    }
}
