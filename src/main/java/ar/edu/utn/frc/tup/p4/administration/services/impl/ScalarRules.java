package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

/** Scalar rules of the global parameters (US-01 CA4). */
public final class ScalarRules {

    /** Upper bound of a percentage. */
    private static final int MAX_PERCENTAGE = 100;

    /** Upper bound of PAR-20, grace window in hours (one week). */
    private static final int MAX_GRACE_HOURS = 168;

    /** Upper bound of PAR-22, AI challenges per student. */
    private static final int MAX_AI_CHALLENGES = 20;

    /** Upper bound of PAR-23, freshness threshold in minutes. */
    private static final int MAX_FRESHNESS_MINUTES = 120;

    /** Constants and static rules only: it must not be instantiated. */
    private ScalarRules() {
    }

    /**
     * Validates a scalar value against the rule of its key.
     *
     * @param key parameter key
     * @param value new value
     * @throws InvalidParameterValueException if the value breaks the rule
     */
    public static void validate(String key, Object value) {
        switch (key) {
            case "PAR-04", "PAR-05", "PAR-10", "PAR-11", "PAR-19" -> validatePercentage(key, value);
            case "PAR-06", "PAR-08", "PAR-13", "PAR-16", "PAR-17", "PAR-18", "PAR-24" ->
                    validatePositiveInteger(key, value);
            case "PAR-20" -> validateIntegerRange(key, value, 1, MAX_GRACE_HOURS);
            case "PAR-22" -> validateIntegerRange(key, value, 1, MAX_AI_CHALLENGES);
            case "PAR-23" -> validateIntegerRange(key, value, 1, MAX_FRESHNESS_MINUTES);
            case "PAR-15" -> validateNonBlankString(key, value);
            default -> {
                // No specific scalar rule: any non-null value is accepted.
            }
        }
    }

    /**
     * Requires a whole percentage between 0 and 100.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validatePercentage(String key, Object value) {
        double num = ValueRulesSupport.requireNumeric(key, value);
        if (num < 0 || num > MAX_PERCENTAGE || num != Math.floor(num)) {
            throw new InvalidParameterValueException(
                    ValueRulesSupport.VALUE_FOR + key + " must be an integer percentage between 0 and 100");
        }
    }

    /**
     * Requires a whole number above zero that fits a Java int.
     *
     * @param key parameter key
     * @param value new value
     */
    private static void validatePositiveInteger(String key, Object value) {
        double num = ValueRulesSupport.requireNumeric(key, value);
        if (num <= 0 || num > Integer.MAX_VALUE || num != Math.floor(num)) {
            throw new InvalidParameterValueException(
                    ValueRulesSupport.VALUE_FOR + key + " must be an integer greater than 0");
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
        double num = ValueRulesSupport.requireNumeric(key, value);
        if (num < min || num > max || num != Math.floor(num)) {
            throw new InvalidParameterValueException(
                    ValueRulesSupport.VALUE_FOR + key + " must be an integer between " + min + " and " + max);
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
            throw new InvalidParameterValueException(
                    ValueRulesSupport.VALUE_FOR + key + " must be a non-blank string");
        }
    }
}
