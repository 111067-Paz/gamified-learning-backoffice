package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

import java.util.List;
import java.util.Map;

/** Structure rules of the global parameters (US-01 CA4). */
final class StructureRules {

    /** Constants and static rules only: it must not be instantiated. */
    private StructureRules() {
    }

    /**
     * Validates a structured value against the rule of its key.
     *
     * @param key parameter key
     * @param value new value
     * @throws InvalidParameterValueException if the value breaks the rule
     */
    static void validate(String key, Object value) {
        switch (key) {
            case "PAR-09" -> validateLevelCurve(key, value);
            case "PAR-01", "PAR-02", "PAR-03", "PAR-07" -> validateMapStructure(key, value);
            default -> throw new InvalidParameterValueException("Unsupported structured parameter: " + key);
        }
    }

    /**
     * Requires a non-empty array or map of levels.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validateLevelCurve(String key, Object value) {
        boolean empty;
        if (value instanceof List<?> list) {
            empty = list.isEmpty();
        } else if (value instanceof Map<?, ?> map) {
            empty = map.isEmpty();
        } else {
            throw new InvalidParameterValueException(
                    ValueRulesSupport.LEVEL_CURVE + key + ") format must be an array or map of levels");
        }
        if (empty) {
            throw new InvalidParameterValueException(ValueRulesSupport.LEVEL_CURVE + key + ") cannot be empty");
        }
    }

    /**
     * Requires a non-empty JSON object.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validateMapStructure(String key, Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new InvalidParameterValueException(
                    "Value format for " + key + " must be a valid JSON object or map");
        }
        if (map.isEmpty()) {
            throw new InvalidParameterValueException("Value structure for " + key + " cannot be empty");
        }
    }
}
