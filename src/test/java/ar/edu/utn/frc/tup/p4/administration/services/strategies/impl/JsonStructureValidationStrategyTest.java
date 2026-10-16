package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("JsonStructureValidationStrategy Tests")
class JsonStructureValidationStrategyTest {

    private JsonStructureValidationStrategy strategy;

    @BeforeEach
    void setUp() {
        strategy = new JsonStructureValidationStrategy();
    }

    @Test
    @DisplayName("supports should return true for OBJECT")
    void supports_objectType_returnsTrue() {
        // GIVEN / WHEN / THEN
        assertTrue(strategy.supports("OBJECT"));
        assertTrue(strategy.supports("object"));
        assertFalse(strategy.supports("INTEGER"));
    }

    @Test
    @DisplayName("validate should accept valid JSON map without rules")
    void validate_validMap_accepts() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("key1", "val1", "key2", 100);

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, map, null));
    }

    @Test
    @DisplayName("validate should reject null")
    void validate_nullValue_throwsException() {
        // GIVEN
        String key = "test.object";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, null, null)
        );

        // THEN
        assertEquals("Parameter value cannot be null for test.object", ex.getMessage());
    }

    @Test
    @DisplayName("validate should reject non-map value")
    void validate_nonMapValue_throwsException() {
        // GIVEN
        String key = "test.object";

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, "not a map", null)
        );

        // THEN
        assertTrue(ex.getMessage().contains("must be a JSON object/map"));
    }

    @Test
    @DisplayName("validate should enforce required keys")
    void validate_missingRequiredKeys_throwsException() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("easy", 100);
        Map<String, Object> rules = Map.of("required_keys", List.of("easy", "medium", "hard"));

        // WHEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, map, rules)
        );

        // THEN
        assertTrue(ex.getMessage().contains("is missing required key: 'medium'"));
    }

    @Test
    @DisplayName("validate should accept when all required keys are present")
    void validate_allRequiredKeysPresent_accepts() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("easy", 100, "medium", 250, "hard", 500);
        Map<String, Object> rules = Map.of("required_keys", List.of("easy", "medium", "hard"));

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, map, rules));
    }

    @Test
    @DisplayName("validate should enforce property count boundaries")
    void validate_propertyCountLimits_enforced() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("k1", 1, "k2", 2, "k3", 3);

        Map<String, Object> minRules = Map.of("min_properties", 4);
        Map<String, Object> maxRules = Map.of("max_properties", 2);

        // WHEN / THEN
        InvalidParameterValueException exMin = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, map, minRules)
        );
        assertTrue(exMin.getMessage().contains("requires at least 4 properties"));

        InvalidParameterValueException exMax = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, map, maxRules)
        );
        assertTrue(exMax.getMessage().contains("allows at most 2 properties"));
    }

    @Test
    @DisplayName("validate should enforce numeric value limits on map entries")
    void validate_numericValueLimits_enforced() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("p1", 5, "p2", 150);
        Map<String, Object> rules = Map.of("value_min", 10.0, "value_max", 100.0);

        // WHEN / THEN
        InvalidParameterValueException ex = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, map, rules)
        );
        assertTrue(ex.getMessage().contains("must be greater than or equal to 10.0")
                || ex.getMessage().contains("must be less than or equal to 100.0"));
    }

    @Test
    @DisplayName("validate should enforce initial_lives <= max_lives relation")
    void validate_livesRelation_enforced() {
        // GIVEN
        String key = "PAR-12";
        Map<String, Object> validMap = Map.of("initial_lives", 3, "max_lives", 5);
        Map<String, Object> invalidMap = Map.of("initial_lives", 6, "max_lives", 5);
        Map<String, Object> negativeMap = Map.of("initial_lives", -1, "max_lives", 5);

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, validMap, null));

        InvalidParameterValueException ex1 = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, invalidMap, null)
        );
        assertEquals("Value for PAR-12 must satisfy 0 <= initial_lives <= max_lives", ex1.getMessage());

        InvalidParameterValueException ex2 = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, negativeMap, null)
        );
        assertEquals("Value for PAR-12 must satisfy 0 <= initial_lives <= max_lives", ex2.getMessage());
    }

    @Test
    @DisplayName("validate should enforce average <= dimension relation")
    void validate_toleranceRelation_enforced() {
        // GIVEN
        String key = "PAR-14";
        Map<String, Object> validMap = Map.of("average", 5, "dimension", 10);
        Map<String, Object> invalidMap = Map.of("average", 15, "dimension", 10);
        Map<String, Object> zeroMap = Map.of("average", 0, "dimension", 10);

        // WHEN / THEN
        assertDoesNotThrow(() -> strategy.validate(key, validMap, null));

        InvalidParameterValueException ex1 = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, invalidMap, null)
        );
        assertEquals("Value for PAR-14 must satisfy 0 < average <= dimension <= 100", ex1.getMessage());

        InvalidParameterValueException ex2 = assertThrows(
                InvalidParameterValueException.class,
                () -> strategy.validate(key, zeroMap, null)
        );
        assertEquals("Value for PAR-14 must satisfy 0 < average <= dimension <= 100", ex2.getMessage());
    }
}
