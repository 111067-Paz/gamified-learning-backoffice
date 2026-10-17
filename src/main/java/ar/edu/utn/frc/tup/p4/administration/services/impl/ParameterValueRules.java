package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

import java.util.Set;

/**
 * Dispatcher of the global parameter value rules (US-01 CA4). The rule
 * families live in {@link ScalarRules}, {@link StructureRules},
 * {@link LivesRules}, {@link Par14ToleranceRules} and {@link EmailDomainRules}.
 */
public final class ParameterValueRules {

    /**
     * Keys seeded as {@code value_type = 'INTEGER'} (V8, V24). Each one needs a
     * rule in {@link ScalarRules}, and V33 repeats this list in SQL.
     */
    static final Set<String> INTEGER_KEYS = Set.of("PAR-04", "PAR-05", "PAR-06", "PAR-08", "PAR-10",
            "PAR-11", "PAR-13", "PAR-16", "PAR-17", "PAR-18", "PAR-19", "PAR-20", "PAR-22", "PAR-23", "PAR-24");

    /** Structured keys whose numbers are all whole: XP, coins, prices and lives. */
    private static final Set<String> WHOLE_NUMBER_STRUCTURES =
            Set.of("PAR-01", "PAR-02", "PAR-03", "PAR-07", "PAR-09", "PAR-12");

    /** The only scalar that is text, so it is not normalized. */
    private static final String TEXT_SCALAR_KEY = "PAR-15";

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
        if (value != null && (INTEGER_KEYS.contains(key) || WHOLE_NUMBER_STRUCTURES.contains(key))) {
            return ValueRulesSupport.wholeNumbersAsLong(value);
        }
        return value;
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
        if (INTEGER_KEYS.contains(key) || TEXT_SCALAR_KEY.equals(key)) {
            ScalarRules.validate(key, value);
            return;
        }
        switch (key) {
            case "PAR-01", "PAR-02", "PAR-03", "PAR-07", "PAR-09" -> StructureRules.validate(key, value);
            case "PAR-14" -> Par14ToleranceRules.validate(key, value);
            case "PAR-12" -> LivesRules.validate(key, value);
            case "PAR-26" -> EmailDomainRules.validate(key, value);
            default -> {
                // No rule: any non-null value is accepted.
            }
        }
    }
}
