package ar.edu.utn.frc.tup.p4.administration.services.impl;

/**
 * Structure rules of the global parameters (US-01 CA4). It dispatches to
 * {@link DifficultyXpRules} (PAR-01, PAR-02), {@link LevelCurveRules}
 * (PAR-09) and {@link CatalogAmountRules} (PAR-03, PAR-07).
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
            case "PAR-03", "PAR-07" -> CatalogAmountRules.validate(key, value);
            default -> throw new IllegalStateException("Unsupported structured parameter: " + key);
        }
    }
}
