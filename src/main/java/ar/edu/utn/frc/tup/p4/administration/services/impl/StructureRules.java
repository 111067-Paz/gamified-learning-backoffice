package ar.edu.utn.frc.tup.p4.administration.services.impl;

import java.util.Locale;

/**
 * Structure rules of the global parameters (US-01 CA4). It dispatches to
 * {@link DifficultyXpRules} (PAR-01, PAR-02), {@link LevelCurveRules}
 * (PAR-09) and {@link CatalogAmountRules} (PAR-03, PAR-07).
 */
public final class StructureRules {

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

    /**
     * Validates a structured value against a canonical rule name (difficulty_xp,
     * catalog_amount, level_curve, lives, tolerance).
     *
     * @param ruleName canonical rule name
     * @param key parameter key
     * @param value new value
     */
    public static void validateByRule(String ruleName, String key, Object value) {
        if (ruleName == null) {
            return;
        }
        switch (ruleName.toLowerCase(Locale.ROOT)) {
            case "difficulty_xp" -> DifficultyXpRules.validate(key, value);
            case "catalog_amount" -> CatalogAmountRules.validate(key, value);
            case "level_curve" -> LevelCurveRules.validate(key, value);
            case "lives" -> LivesRules.validate(key, value);
            case "tolerance" -> Par14ToleranceRules.validate(key, value);
            default -> throw new IllegalArgumentException("Unknown structure rule: " + ruleName);
        }
    }
}
