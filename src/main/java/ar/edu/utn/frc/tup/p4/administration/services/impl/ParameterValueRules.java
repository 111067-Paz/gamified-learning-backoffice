package ar.edu.utn.frc.tup.p4.administration.services.impl;

import java.util.Set;

/**
 * Normalization of the global parameter values (US-01 CA4): whole numbers
 * are written as integers before the validation service checks them. The
 * checks live in the validation strategies.
 */
public final class ParameterValueRules {

    /**
     * Keys seeded as {@code value_type = 'INTEGER'} (V8, V24, V43).
     * V33 repeats the list up to PAR-24 in SQL.
     */
    static final Set<String> INTEGER_KEYS = Set.of("PAR-04", "PAR-05", "PAR-06", "PAR-08", "PAR-10",
            "PAR-11", "PAR-13", "PAR-16", "PAR-17", "PAR-18", "PAR-19", "PAR-20", "PAR-22", "PAR-23", "PAR-24",
            "PAR-27");

    /** Structured keys whose numbers are all whole: XP, coins, prices and lives. */
    private static final Set<String> WHOLE_NUMBER_STRUCTURES =
            Set.of("PAR-01", "PAR-02", "PAR-03", "PAR-07", "PAR-09", "PAR-12");

    /** Constants and static rules only: it must not be instantiated. */
    private ParameterValueRules() {
    }

    /**
     * Writes whole numbers as integers (300.0 as 300) in XP, coins, prices, PAR-12
     * and every INTEGER scalar. It never reorders. Call it before validating.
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
}
