package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared helpers of the global parameter value rules (US-01 CA4).
 */
final class ValueRulesSupport {

    /** Common prefix of the value error messages. */
    static final String VALUE_FOR = "Value for ";

    /** Common prefix of the level curve error messages. */
    static final String LEVEL_CURVE = "Level curve (";

    /** Upper bound of a percentage. */
    static final int MAX_PERCENTAGE = 100;

    /** Constants and static helpers only: it must not be instantiated. */
    private ValueRulesSupport() {
    }

    /**
     * Reads the value as a number.
     *
     * @param key parameter key
     * @param value new value
     * @return the numeric value
     */
    static double requireNumeric(String key, Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        throw new InvalidParameterValueException("Data type for " + key + " must be numeric");
    }

    /**
     * Requires a non-empty object whose fields are all numeric.
     *
     * @param key parameter key
     * @param value new value
     * @return the fields as numbers
     */
    static Map<String, Number> requireObjectOfNumbers(String key, Object value) {
        if (!(value instanceof Map<?, ?> map) || map.isEmpty()) {
            throw new InvalidParameterValueException(
                    "Value format for " + key + " must be a non-empty JSON object");
        }
        Map<String, Number> numbers = new HashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String field)) {
                throw new InvalidParameterValueException("Value keys for " + key + " must be strings");
            }
            if (!(entry.getValue() instanceof Number number)) {
                throw new InvalidParameterValueException("Value fields for " + key + " must be numeric");
            }
            numbers.put(field, number);
        }
        return numbers;
    }

    /**
     * Reads a required numeric field of a parameter object.
     *
     * @param key parameter key
     * @param fields numeric fields of the value
     * @param field field name
     * @return the numeric value
     */
    static double requireField(String key, Map<String, Number> fields, String field) {
        Number number = fields.get(field);
        if (number == null) {
            throw new InvalidParameterValueException("Value for " + key + " is missing field '" + field + "'");
        }
        return number.doubleValue();
    }
}
