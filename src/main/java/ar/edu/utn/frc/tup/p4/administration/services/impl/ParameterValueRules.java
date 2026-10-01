package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Range and structure rules of the global parameter values, per the
 * PARAMETROS.md catalog (US-01 CA4). Stateless: every rule is static.
 */
public final class ParameterValueRules {

    /** Upper bound of a percentage. */
    private static final int MAX_PERCENTAGE = 100;

    /** Upper bound of PAR-20, grace window in hours (one week). */
    private static final int MAX_GRACE_HOURS = 168;

    /** Upper bound of PAR-22, AI challenges per student. */
    private static final int MAX_AI_CHALLENGES = 20;

    /** Upper bound of PAR-23, freshness threshold in minutes. */
    private static final int MAX_FRESHNESS_MINUTES = 120;

    /** Common prefix of the value error messages. */
    private static final String VALUE_FOR = "Value for ";

    /** Common prefix of the level curve error messages. */
    private static final String LEVEL_CURVE = "Level curve (";

    /** Constants and static rules only: it must not be instantiated. */
    private ParameterValueRules() {
    }

    /**
     * Validates a new value against the rule of its key; keys without a rule
     * accept any non-null value.
     *
     * @param key parameter key, e.g. PAR-13
     * @param value new value, free JSON
     * @throws InvalidParameterValueException if the value breaks the rule
     */
    public static void validate(String key, Object value) {
        if (value == null) {
            throw new InvalidParameterValueException("Parameter value cannot be null");
        }

        switch (key) {
            case "PAR-04", "PAR-05", "PAR-10", "PAR-11", "PAR-19" -> validatePercentage(key, value);
            case "PAR-06", "PAR-08", "PAR-13", "PAR-16", "PAR-17", "PAR-18", "PAR-24" ->
                    validatePositiveInteger(key, value);
            case "PAR-20" -> validateIntegerRange(key, value, 1, MAX_GRACE_HOURS);
            case "PAR-22" -> validateIntegerRange(key, value, 1, MAX_AI_CHALLENGES);
            case "PAR-23" -> validateIntegerRange(key, value, 1, MAX_FRESHNESS_MINUTES);
            case "PAR-15" -> validateNonBlankString(key, value);
            case "PAR-09" -> validateLevelCurve(key, value);
            case "PAR-01", "PAR-02", "PAR-03", "PAR-07" -> validateMapStructure(key, value);
            case "PAR-14" -> validatePar14Tolerance(key, value);
            case "PAR-12" -> validatePar12Lives(key, value);
            default -> {
                // No specific rule: any non-null JSON value is accepted.
            }
        }
    }

    /**
     * Requires a non-blank string.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validateNonBlankString(String key, Object value) {
        if (!(value instanceof String str) || str.isBlank()) {
            throw new InvalidParameterValueException(VALUE_FOR + key + " must be a non-blank string");
        }
    }

    /**
     * Requires a whole number inside an inclusive range.
     *
     * @param key parameter key
     * @param value new value
     * @param min lowest accepted value
     * @param max highest accepted value
     */
    private static void validateIntegerRange(String key, Object value, int min, int max) {
        double num = requireNumeric(key, value);
        if (num < min || num > max || num != Math.floor(num)) {
            throw new InvalidParameterValueException(
                    VALUE_FOR + key + " must be an integer between " + min + " and " + max);
        }
    }

    /**
     * Requires a whole percentage between 0 and 100.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validatePercentage(String key, Object value) {
        double num = requireNumeric(key, value);
        if (num < 0 || num > MAX_PERCENTAGE || num != Math.floor(num)) {
            throw new InvalidParameterValueException(
                    VALUE_FOR + key + " must be an integer percentage between 0 and 100");
        }
    }

    /**
     * Requires a whole number above zero that fits a Java int.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validatePositiveInteger(String key, Object value) {
        double num = requireNumeric(key, value);
        if (num <= 0 || num > Integer.MAX_VALUE || num != Math.floor(num)) {
            throw new InvalidParameterValueException(VALUE_FOR + key + " must be an integer greater than 0");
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
                    LEVEL_CURVE + key + ") format must be an array or map of levels");
        }
        if (empty) {
            throw new InvalidParameterValueException(LEVEL_CURVE + key + ") cannot be empty");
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

    /**
     * Requires the Golden Set tolerance of PAR-14 (Skill Hub
     * {@code backoffice-t07-evaluacion-llm-contract}): an object with numeric
     * {@code average} and {@code dimension} fields satisfying
     * {@code 0 < average <= dimension <= 100}.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validatePar14Tolerance(String key, Object value) {
        Map<String, Number> fields = requireObjectOfNumbers(key, value);
        double average = requireField(key, fields, "average");
        double dimension = requireField(key, fields, "dimension");
        if (average <= 0 || average > MAX_PERCENTAGE
                || dimension <= 0 || dimension > MAX_PERCENTAGE
                || average > dimension) {
            throw new InvalidParameterValueException(
                    VALUE_FOR + key + " must satisfy 0 < average <= dimension <= " + MAX_PERCENTAGE);
        }
    }

    /**
     * Requires the lives capacity of PAR-12 (Skill Hub
     * {@code backoffice-t08-banco-contract}): integer {@code initialLives} and
     * {@code maxLives} satisfying {@code 1 <= initialLives <= maxLives}.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validatePar12Lives(String key, Object value) {
        Map<String, Number> fields = requireObjectOfNumbers(key, value);
        double initial = requireField(key, fields, "initialLives");
        double max = requireField(key, fields, "maxLives");
        if (initial < 1 || max < 1 || initial > max
                || initial != Math.floor(initial) || max != Math.floor(max)) {
            throw new InvalidParameterValueException(
                    VALUE_FOR + key + " must satisfy 1 <= initialLives <= maxLives (integers)");
        }
    }

    /**
     * Requires a non-empty object whose fields are all numeric.
     *
     * @param key parameter key
     * @param value new value
     * @return the fields as numbers
     */
    private static Map<String, Number> requireObjectOfNumbers(String key, Object value) {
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
    private static double requireField(String key, Map<String, Number> fields, String field) {
        Number number = fields.get(field);
        if (number == null) {
            throw new InvalidParameterValueException("Value for " + key + " is missing field '" + field + "'");
        }
        return number.doubleValue();
    }

    /**
     * Reads the value as a number.
     *
     * @param key parameter key
     * @param value new value
     * @return the numeric value
     */
    private static double requireNumeric(String key, Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        throw new InvalidParameterValueException("Data type for " + key + " must be numeric");
    }
}
