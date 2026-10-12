package ar.edu.utn.frc.tup.p4.administration.services.impl;

/**
 * Structure rules of the global parameters (US-01 CA4). It dispatches to
 * {@link DifficultyXpRules} (PAR-01, PAR-02) and {@link LevelCurveRules}
 * (PAR-09); PAR-03 and PAR-07 only need a non-empty JSON object.
 */
final class StructureRules {

    /** Constants and static rules only: it must not be instantiated. */
    private StructureRules() {
    }

    /**
     * Validates a structured value against the rule of its key.
     *
     * @param key parameter key
     * @param value new value
     */
    static void validate(String key, Object value) {
        switch (key) {
            case "PAR-09" -> LevelCurveRules.validate(key, value);
            case "PAR-01", "PAR-02" -> DifficultyXpRules.validate(key, value);
            case "PAR-03", "PAR-07" -> XpValueRules.requireNonEmptyMap(key, value);
            default -> throw new IllegalStateException("Unsupported structured parameter: " + key);
        }
    }

    /**
     * Writes whole decimals as integers (1000.0 as 1000). It never reorders
     * the XP: validate() rejects values that do not grow.
     *
     * @param key parameter key
     * @param value new value as sent
     * @return the value with whole decimals written as integers
     */
    static Object normalize(String key, Object value) {
        return switch (key) {
            case "PAR-01", "PAR-02", "PAR-03", "PAR-07", "PAR-09" -> XpValueRules.wholeNumbersAsLong(value);
            default -> value;
        };
    }
}
