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
     * Puts the XP of difficulties or levels in ascending order. A value
     * that cannot be ordered comes back as sent, so validate() reports it.
     *
     * @param key parameter key
     * @param value new value as sent
     * @return the value with its XP in ascending order
     */
    static Object normalize(String key, Object value) {
        return switch (key) {
            case "PAR-09" -> LevelCurveOrdering.normalize(value);
            case "PAR-01", "PAR-02" -> DifficultyXpRules.normalize(value);
            default -> value;
        };
    }
}
