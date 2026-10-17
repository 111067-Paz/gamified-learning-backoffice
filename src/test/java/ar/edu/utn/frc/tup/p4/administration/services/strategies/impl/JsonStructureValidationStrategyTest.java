package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ValidationErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    @DisplayName("supports should return true for OBJECT and JSON_STRUCTURE synonym")
    void supports_objectAndJsonStructureTypes_returnsTrue() {
        // GIVEN / WHEN / THEN
        assertTrue(strategy.supports("OBJECT"));
        assertTrue(strategy.supports("object"));
        assertTrue(strategy.supports("JSON_STRUCTURE"));
        assertTrue(strategy.supports("json_structure"));
        assertFalse(strategy.supports("INTEGER"));
    }

    @Test
    @DisplayName("validate should accept valid JSON map without rules")
    void validate_validMap_accepts() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("key1", "val1", "key2", 100);

        // WHEN
        ValidationResult result = strategy.validate(key, map, null);

        // THEN
        assertTrue(result.isValid());
        assertTrue(result.getErrors().isEmpty());
    }

    @Test
    @DisplayName("validate should reject null")
    void validate_nullValue_returnsInvalid() {
        // GIVEN
        String key = "test.object";

        // WHEN
        ValidationResult result = strategy.validate(key, null, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.EMPTY_VALUE, result.getErrors().get(0).getCode());
        assertEquals("Parameter value cannot be null for test.object", result.getErrors().get(0).getMessage());
    }

    @Test
    @DisplayName("validate should reject non-map value")
    void validate_nonMapValue_returnsInvalid() {
        // GIVEN
        String key = "test.object";

        // WHEN
        ValidationResult result = strategy.validate(key, "not a map", null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        assertEquals(ValidationErrorCode.WRONG_TYPE, result.getErrors().get(0).getCode());
        assertTrue(result.getErrors().get(0).getMessage().contains("must be a JSON object/map"));
    }

    @Test
    @DisplayName("validate should enforce required keys")
    void validate_missingRequiredKeys_returnsInvalid() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("easy", 100);
        Map<String, Object> rules = Map.of("required_keys", List.of("easy", "medium", "hard"));

        // WHEN
        ValidationResult result = strategy.validate(key, map, rules);

        // THEN
        assertFalse(result.isValid());
        assertEquals(2, result.getErrors().size());
        assertEquals(ValidationErrorCode.REQUIRED_FIELD_MISSING, result.getErrors().get(0).getCode());
        assertEquals("medium", result.getErrors().get(0).getField());
        assertEquals("hard", result.getErrors().get(1).getField());
    }

    @Test
    @DisplayName("validate should accept when all required keys are present")
    void validate_allRequiredKeysPresent_accepts() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("easy", 100, "medium", 250, "hard", 500);
        Map<String, Object> rules = Map.of("required_keys", List.of("easy", "medium", "hard"));

        // WHEN
        ValidationResult result = strategy.validate(key, map, rules);

        // THEN
        assertTrue(result.isValid());
        assertTrue(result.getErrors().isEmpty());
    }

    @Test
    @DisplayName("validate should enforce property count boundaries")
    void validate_propertyCountLimits_returnsInvalid() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("k1", 1, "k2", 2, "k3", 3);

        Map<String, Object> minRules = Map.of("min_properties", 4);
        Map<String, Object> maxRules = Map.of("max_properties", 2);

        // WHEN / THEN
        ValidationResult resMin = strategy.validate(key, map, minRules);
        assertFalse(resMin.isValid());
        assertEquals(ValidationErrorCode.OUT_OF_RANGE, resMin.getErrors().get(0).getCode());
        assertTrue(resMin.getErrors().get(0).getMessage().contains("requires at least 4 properties"));

        ValidationResult resMax = strategy.validate(key, map, maxRules);
        assertFalse(resMax.isValid());
        assertEquals(ValidationErrorCode.OUT_OF_RANGE, resMax.getErrors().get(0).getCode());
        assertTrue(resMax.getErrors().get(0).getMessage().contains("allows at most 2 properties"));
    }

    @Test
    @DisplayName("validate should enforce numeric value limits on map entries")
    void validate_numericValueLimits_returnsInvalid() {
        // GIVEN
        String key = "test.object";
        Map<String, Object> map = Map.of("p1", 5, "p2", 150);
        Map<String, Object> rules = Map.of("value_min", 10.0, "value_max", 100.0);

        // WHEN
        ValidationResult result = strategy.validate(key, map, rules);

        // THEN
        assertFalse(result.isValid());
        assertEquals(2, result.getErrors().size());
        assertEquals(ValidationErrorCode.OUT_OF_RANGE, result.getErrors().get(0).getCode());
        assertEquals(ValidationErrorCode.OUT_OF_RANGE, result.getErrors().get(1).getCode());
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
        ValidationResult validRes = strategy.validate(key, validMap, null);
        assertTrue(validRes.isValid());

        ValidationResult invalidRes = strategy.validate(key, invalidMap, null);
        assertFalse(invalidRes.isValid());
        assertEquals(ValidationErrorCode.INVALID_STRUCTURE, invalidRes.getErrors().get(0).getCode());
        assertEquals("Value for PAR-12 must satisfy 0 <= initial_lives <= max_lives", invalidRes.getErrors().get(0).getMessage());

        ValidationResult negativeRes = strategy.validate(key, negativeMap, null);
        assertFalse(negativeRes.isValid());
        assertEquals(ValidationErrorCode.INVALID_STRUCTURE, negativeRes.getErrors().get(0).getCode());
        assertEquals("Value for PAR-12 must satisfy 0 <= initial_lives <= max_lives", negativeRes.getErrors().get(0).getMessage());

        Map<String, Object> decimalMap = Map.of("initial_lives", 2.5, "max_lives", 5);
        ValidationResult decimalRes = strategy.validate(key, decimalMap, null);
        assertFalse(decimalRes.isValid());
        assertEquals(ValidationErrorCode.NOT_WHOLE_NUMBER, decimalRes.getErrors().get(0).getCode());
    }

    @Test
    @DisplayName("validate should reject non-numeric values in lives relation")
    void validate_livesRelation_nonNumeric_returnsInvalid() {
        // GIVEN
        String key = "PAR-12";
        Map<String, Object> nonNumericMap = Map.of("initial_lives", "abc", "max_lives", 5);

        // WHEN
        ValidationResult result = strategy.validate(key, nonNumericMap, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(ValidationErrorCode.WRONG_TYPE, result.getErrors().get(0).getCode());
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
        ValidationResult validRes = strategy.validate(key, validMap, null);
        assertTrue(validRes.isValid());

        ValidationResult invalidRes = strategy.validate(key, invalidMap, null);
        assertFalse(invalidRes.isValid());
        assertEquals(ValidationErrorCode.INVALID_STRUCTURE, invalidRes.getErrors().get(0).getCode());
        assertEquals("Value for PAR-14 must satisfy 0 < average <= dimension <= 100", invalidRes.getErrors().get(0).getMessage());

        ValidationResult zeroRes = strategy.validate(key, zeroMap, null);
        assertFalse(zeroRes.isValid());
        assertEquals(ValidationErrorCode.INVALID_STRUCTURE, zeroRes.getErrors().get(0).getCode());
        assertEquals("Value for PAR-14 must satisfy 0 < average <= dimension <= 100", zeroRes.getErrors().get(0).getMessage());
    }

    @Test
    @DisplayName("validate should reject non-numeric values in tolerance relation")
    void validate_toleranceRelation_nonNumeric_returnsInvalid() {
        // GIVEN
        String key = "PAR-14";
        Map<String, Object> nonNumericMap = Map.of("average", "invalid", "dimension", 10);

        // WHEN
        ValidationResult result = strategy.validate(key, nonNumericMap, null);

        // THEN
        assertFalse(result.isValid());
        assertEquals(ValidationErrorCode.WRONG_TYPE, result.getErrors().get(0).getCode());
    }
}

