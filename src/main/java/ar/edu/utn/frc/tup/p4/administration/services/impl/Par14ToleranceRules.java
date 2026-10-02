package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

import java.util.Map;

/** Rule of the PAR-14 Golden Set tolerance (Skill Hub). */
public final class Par14ToleranceRules {

    /** Upper bound of the tolerance fields. */
    private static final int MAX_PERCENTAGE = 100;

    /** Constants and static rules only: it must not be instantiated. */
    private Par14ToleranceRules() {
    }

    /**
     * Requires numeric {@code average} and {@code dimension} with
     * {@code 0 < average <= dimension <= 100}.
     *
     * @param key parameter key
     * @param value new value
     * @throws InvalidParameterValueException if the value breaks the rule
     */
    public static void validate(String key, Object value) {
        Map<String, Number> fields = ValueRulesSupport.requireObjectOfNumbers(key, value);
        double average = ValueRulesSupport.requireField(key, fields, "average");
        double dimension = ValueRulesSupport.requireField(key, fields, "dimension");
        if (average <= 0 || average > MAX_PERCENTAGE
                || dimension <= 0 || dimension > MAX_PERCENTAGE
                || average > dimension) {
            throw new InvalidParameterValueException(
                    ValueRulesSupport.VALUE_FOR + key
                            + " must satisfy 0 < average <= dimension <= " + MAX_PERCENTAGE);
        }
    }
}
