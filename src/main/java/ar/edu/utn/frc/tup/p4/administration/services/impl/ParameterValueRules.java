package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

/**
 * Dispatcher of the global parameter value rules (US-01 CA4). The rule
 * families live in {@link ScalarRules}, {@link StructureRules},
 * {@link LivesRules} and {@link Par14ToleranceRules}.
 */
public final class ParameterValueRules {

    /** Constants and static rules only: it must not be instantiated. */
    private ParameterValueRules() {
    }

    /**
     * Writes whole numbers as integers (300.0 as 300) in XP, coins, prices, PAR-12
     * and every INTEGER scalar. It never reorders. Call it before validate().
     *
     * @param key parameter key, e.g. PAR-01
     * @param value new value, free JSON
     * @return the value with its whole numbers written as integers
     */
    public static Object normalize(String key, Object value) {
        if (value == null) {
            return null;
        }
        return switch (key) {
            case "PAR-01", "PAR-02", "PAR-09" -> StructureRules.normalize(key, value);
            case "PAR-03", "PAR-07", "PAR-12", "PAR-04", "PAR-05", "PAR-06", "PAR-08", "PAR-10", "PAR-11",
                    "PAR-13", "PAR-16", "PAR-17", "PAR-18", "PAR-19", "PAR-20", "PAR-22", "PAR-23", "PAR-24" ->
                    XpValueRules.wholeNumbersAsLong(value);
            default -> value;
        };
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
            case "PAR-01", "PAR-02", "PAR-03", "PAR-07", "PAR-09" -> StructureRules.validate(key, value);
            case "PAR-14" -> Par14ToleranceRules.validate(key, value);
            case "PAR-12" -> LivesRules.validate(key, value);
            case "PAR-04", "PAR-05", "PAR-06", "PAR-08", "PAR-10", "PAR-11", "PAR-13", "PAR-15",
                    "PAR-16", "PAR-17", "PAR-18", "PAR-19", "PAR-20", "PAR-22", "PAR-23", "PAR-24" ->
                    ScalarRules.validate(key, value);
            default -> {
                // No rule: any non-null value is accepted.
            }
        }
    }
}
