package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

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
            case "PAR-08", "PAR-13", "PAR-16", "PAR-17", "PAR-18" -> validatePositiveInteger(key, value);
            case "PAR-20" -> validateIntegerRange(key, value, 1, MAX_GRACE_HOURS);
            case "PAR-22" -> validateIntegerRange(key, value, 1, MAX_AI_CHALLENGES);
            case "PAR-23" -> validateIntegerRange(key, value, 1, MAX_FRESHNESS_MINUTES);
            case "PAR-15" -> validateNonBlankString(key, value);
            case "PAR-09" -> validateLevelCurve(key, value);
            case "PAR-01", "PAR-02", "PAR-14" -> validateMapStructure(key, value);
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
