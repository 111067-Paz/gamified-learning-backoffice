package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Scaling rules of PAR-01 and PAR-02 (difficulties and XP) and PAR-09 (level curve), and the
 * ordering of their XP.
 */
@Tag("unit")
class StructureRulesTest {

    /**
     * Builds a level curve map level_1..level_count, with XP 100, 200, 300...
     *
     * @param count number of levels
     * @return the map, in insertion order
     */
    private static Map<String, Integer> levelMap(int count) {
        Map<String, Integer> levels = new LinkedHashMap<>();
        for (int level = 1; level <= count; level++) {
            levels.put("level_" + level, level * 100);
        }
        return levels;
    }

    /**
     * Builds a difficulty map tier1..tier{count}, with XP 10, 20, 30...
     *
     * @param count number of difficulties
     * @return the map, in insertion order
     */
    private static Map<String, Integer> difficultyMap(int count) {
        Map<String, Integer> difficulties = new LinkedHashMap<>();
        for (int tier = 1; tier <= count; tier++) {
            difficulties.put("tier" + tier, tier * 10);
        }
        return difficulties;
    }

    /**
     * Asserts the rule rejects the value with a message that mentions the given fragment.
     *
     * @param fragment text the error message must contain
     * @param action the validation to run
     */
    private static void assertRejected(String fragment, Executable action) {
        InvalidParameterValueException exception = assertThrows(InvalidParameterValueException.class, action);
        assertTrue(exception.getMessage().contains(fragment),
                () -> "Expected message to contain '" + fragment + "' but was '" + exception.getMessage() + "'");
    }

    @Test
    @DisplayName("A difficulty map accepts names that are not easy, medium or hard")
    void validate_customDifficultyNames_accepted() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-01",
                Map.of("easy", 100, "legendary", 900)));
    }

    @Test
    @DisplayName("A difficulty map accepts up to ten difficulties")
    void validate_tenDifficulties_accepted() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-02", difficultyMap(10)));
    }

    @Test
    @DisplayName("A difficulty map with eleven difficulties is rejected")
    void validate_elevenDifficulties_rejected() {
        // WHEN / THEN
        assertRejected("allows at most 10 difficulties",
                () -> ParameterValueRules.validate("PAR-02", difficultyMap(11)));
    }

    @Test
    @DisplayName("A difficulty XP at the limit is accepted and one above it is rejected")
    void validate_difficultyXpBoundary_acceptsLimitRejectsAbove() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-01", Map.of("easy", 10_000)));
        assertRejected("XP values for PAR-01 must be whole numbers between 0 and 10000",
                () -> ParameterValueRules.validate("PAR-01", Map.of("easy", 10_001)));
    }

    @Test
    @DisplayName("The 123.123 XP accepted before the cap is now rejected")
    void validate_xpFarAboveCap_rejected() {
        // WHEN / THEN
        assertRejected("must be whole numbers between 0 and 10000",
                () -> ParameterValueRules.validate("PAR-01", Map.of("easy", 123_123)));
    }

    @Test
    @DisplayName("A negative or fractional difficulty XP is rejected")
    void validate_negativeOrFractionalXp_rejected() {
        // WHEN / THEN
        assertRejected("must be whole numbers", () -> ParameterValueRules.validate("PAR-02", Map.of("low", -1)));
        assertRejected("must be whole numbers", () -> ParameterValueRules.validate("PAR-02", Map.of("low", 2.5)));
    }

    @Test
    @DisplayName("A difficulty name that starts with a digit is rejected")
    void validate_difficultyNameStartingWithDigit_rejected() {
        // WHEN / THEN
        assertRejected("must start with a letter",
                () -> ParameterValueRules.validate("PAR-01", Map.of("1facil", 100)));
    }

    @Test
    @DisplayName("Two difficulties with the same XP are rejected")
    void validate_sameXpInTwoDifficulties_rejected() {
        // WHEN / THEN
        assertRejected("must be different for each difficulty",
                () -> ParameterValueRules.validate("PAR-01", Map.of("easy", 100, "medium", 100)));
    }

    @Test
    @DisplayName("A level curve accepts two hundred strictly increasing levels")
    void validate_twoHundredLevels_accepted() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", levelMap(200)));
    }

    @Test
    @DisplayName("A level curve with two hundred and one levels is rejected")
    void validate_twoHundredAndOneLevels_rejected() {
        // WHEN / THEN
        assertRejected("allows at most 200 levels",
                () -> ParameterValueRules.validate("PAR-09", levelMap(201)));
    }

    @Test
    @DisplayName("A level curve sorts keys by their number, so level_10 follows level_2")
    void validate_levelKeysSortedByNumber_accepted() {
        // GIVEN: a map whose text order would put level_10 before level_2
        Map<String, Integer> levels = Map.of("level_10", 900, "level_2", 300, "level_1", 0);

        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", levels));
    }

    @Test
    @DisplayName("A level curve whose XP does not increase is rejected")
    void validate_nonIncreasingXp_rejected() {
        // WHEN / THEN
        assertRejected("XP must increase strictly",
                () -> ParameterValueRules.validate("PAR-09", List.of(0, 500, 500)));
        assertRejected("XP must increase strictly",
                () -> ParameterValueRules.validate("PAR-09", Map.of("level_1", 0, "level_2", 300, "level_3", 200)));
    }

    @Test
    @DisplayName("A level key without a number is rejected when there are several levels to order")
    void validate_levelKeyWithoutNumberAmongSeveral_rejected() {
        // WHEN / THEN
        assertRejected("must end with the level number",
                () -> ParameterValueRules.validate("PAR-09", Map.of("basic", 0, "advanced", 100)));
    }

    @Test
    @DisplayName("A single level may have a key without a number")
    void validate_singleLevelWithoutNumber_accepted() {
        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", Map.of("level", 1)));
    }

    @Test
    @DisplayName("A level curve accepts level objects with xpRequerida that increase")
    void validate_levelObjectsIncreasing_accepted() {
        // GIVEN
        List<Map<String, Object>> levels = List.of(
                Map.of("nivel", 1, "xpRequerida", 0),
                Map.of("nivel", 2, "xpRequerida", 500));

        // WHEN / THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", levels));
    }

    @Test
    @DisplayName("A level curve object with a decreasing xpRequerida is rejected")
    void validate_levelObjectsDecreasing_rejected() {
        // GIVEN
        List<Map<String, Object>> levels = List.of(
                Map.of("nivel", 1, "xpRequerida", 0),
                Map.of("nivel", 2, "xpRequerida", 500),
                Map.of("nivel", 3, "xpRequerida", 400));

        // WHEN / THEN
        assertRejected("XP must increase strictly",
                () -> ParameterValueRules.validate("PAR-09", levels));
    }

    @Test
    @DisplayName("A level with a null XP is rejected with a rule message, not a null pointer")
    void validate_nullLevelXp_rejectedWithRuleMessage() {
        // GIVEN
        Map<String, Object> level = new LinkedHashMap<>();
        level.put("level_1", null);

        // WHEN / THEN
        assertRejected("must be a number or an object with xpRequerida",
                () -> ParameterValueRules.validate("PAR-09", List.of(level)));
    }

    @Test
    @DisplayName("Difficulties out of order get the XP in ascending order, keeping the names in the sent order")
    void normalize_difficultiesOutOfOrder_handsOutAscendingXp() {
        // GIVEN: easy was raised to 1000 while medium and hard kept 250 and 500
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("easy", 1000);
        sent.put("medium", 250);
        sent.put("hard", 500);

        // WHEN
        Object normalized = ParameterValueRules.normalize("PAR-01", sent);

        // THEN
        Map<?, ?> result = (Map<?, ?>) normalized;
        assertEquals(List.of("easy", "medium", "hard"), new ArrayList<>(result.keySet()));
        assertEquals(250, ((Number) result.get("easy")).intValue());
        assertEquals(500, ((Number) result.get("medium")).intValue());
        assertEquals(1000, ((Number) result.get("hard")).intValue());
    }

    @Test
    @DisplayName("Custom difficulties are ordered by the position they were sent in")
    void normalize_customDifficulties_followTheSentOrder() {
        // GIVEN: muy_facil first, then facil, then dificil, with the XP mixed up
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("muy_facil", 400);
        sent.put("facil", 100);
        sent.put("dificil", 300);

        // WHEN
        Map<?, ?> result = (Map<?, ?>) ParameterValueRules.normalize("PAR-02", sent);

        // THEN
        assertEquals(100, ((Number) result.get("muy_facil")).intValue());
        assertEquals(300, ((Number) result.get("facil")).intValue());
        assertEquals(400, ((Number) result.get("dificil")).intValue());
    }

    @Test
    @DisplayName("A level map out of order gets ascending XP by level number")
    void normalize_levelMapOutOfOrder_handsOutAscendingXp() {
        // GIVEN
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("level_1", 1000);
        sent.put("level_2", 250);
        sent.put("level_3", 500);

        // WHEN
        Map<?, ?> result = (Map<?, ?>) ParameterValueRules.normalize("PAR-09", sent);

        // THEN
        assertEquals(250, ((Number) result.get("level_1")).intValue());
        assertEquals(500, ((Number) result.get("level_2")).intValue());
        assertEquals(1000, ((Number) result.get("level_3")).intValue());
    }

    @Test
    @DisplayName("Level keys are ordered by number, so level_10 is the last of three levels")
    void normalize_levelMapWithLevelTen_ordersByNumber() {
        // GIVEN: level_10 sent before level_2
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("level_10", 0);
        sent.put("level_1", 900);
        sent.put("level_2", 300);

        // WHEN
        Map<?, ?> result = (Map<?, ?>) ParameterValueRules.normalize("PAR-09", sent);

        // THEN
        assertEquals(0, ((Number) result.get("level_1")).intValue());
        assertEquals(300, ((Number) result.get("level_2")).intValue());
        assertEquals(900, ((Number) result.get("level_10")).intValue());
    }

    @Test
    @DisplayName("A list of level numbers out of order is sorted")
    void normalize_levelListOfNumbers_sortsAscending() {
        // WHEN
        Object result = ParameterValueRules.normalize("PAR-09", List.of(1000, 250, 500));

        // THEN
        assertEquals(List.of(250, 500, 1000), result);
    }

    @Test
    @DisplayName("A list of level objects out of order keeps each level number and sorts the XP")
    void normalize_levelObjectsOutOfOrder_keepsLevelNumbersAndSortsXp() {
        // GIVEN
        List<Map<String, Object>> sent = List.of(
                Map.of("nivel", 1, "xpRequerida", 500),
                Map.of("nivel", 2, "xpRequerida", 0));

        // WHEN
        List<?> result = (List<?>) ParameterValueRules.normalize("PAR-09", sent);

        // THEN
        Map<?, ?> first = (Map<?, ?>) result.get(0);
        Map<?, ?> second = (Map<?, ?>) result.get(1);
        assertEquals(1, ((Number) first.get("nivel")).intValue());
        assertEquals(0, ((Number) first.get("xpRequerida")).intValue());
        assertEquals(2, ((Number) second.get("nivel")).intValue());
        assertEquals(500, ((Number) second.get("xpRequerida")).intValue());
    }

    @Test
    @DisplayName("A value already in order keeps the same XP after normalizing")
    void normalize_valueAlreadyInOrder_keepsXp() {
        // GIVEN
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("easy", 100);
        sent.put("medium", 250);
        sent.put("hard", 500);

        // WHEN
        Object result = ParameterValueRules.normalize("PAR-01", sent);

        // THEN
        assertEquals(sent, result);
    }

    @Test
    @DisplayName("A value that cannot be ordered comes back as it was sent")
    void normalize_valueThatCannotBeOrdered_returnedAsSent() {
        // GIVEN
        Map<String, Object> nonNumeric = new LinkedHashMap<>();
        nonNumeric.put("easy", "alto");
        Map<String, Integer> levelWithoutNumber = new LinkedHashMap<>();
        levelWithoutNumber.put("basic", 0);

        // WHEN / THEN
        assertSame(nonNumeric, ParameterValueRules.normalize("PAR-01", nonNumeric));
        assertSame(levelWithoutNumber, ParameterValueRules.normalize("PAR-09", levelWithoutNumber));
        assertEquals("flat", ParameterValueRules.normalize("PAR-09", "flat"));
    }

    @Test
    @DisplayName("A key without ordering rules and a null value come back unchanged")
    void normalize_keyWithoutRuleOrNullValue_unchanged() {
        // GIVEN
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("a", 3);
        sent.put("b", 1);

        // WHEN / THEN
        assertSame(sent, ParameterValueRules.normalize("PAR-03", sent));
        assertNull(ParameterValueRules.normalize("PAR-01", null));
    }

    @Test
    @DisplayName("Out-of-order difficulties pass validation once they are normalized")
    void validate_normalizedDifficulties_accepted() {
        // GIVEN
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("easy", 1000);
        sent.put("medium", 250);
        sent.put("hard", 500);

        // WHEN
        Object normalized = ParameterValueRules.normalize("PAR-01", sent);

        // THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-01", normalized));
    }

    @Test
    @DisplayName("Out-of-order levels pass validation once they are normalized")
    void validate_normalizedLevels_accepted() {
        // GIVEN
        Map<String, Integer> sent = new LinkedHashMap<>();
        sent.put("level_1", 1000);
        sent.put("level_2", 250);
        sent.put("level_3", 500);

        // WHEN
        Object normalized = ParameterValueRules.normalize("PAR-09", sent);

        // THEN
        assertDoesNotThrow(() -> ParameterValueRules.validate("PAR-09", normalized));
    }
}
