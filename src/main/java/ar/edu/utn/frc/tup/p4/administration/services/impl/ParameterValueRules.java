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
            default -> ScalarRules.validate(key, value);
        }
    }
}
