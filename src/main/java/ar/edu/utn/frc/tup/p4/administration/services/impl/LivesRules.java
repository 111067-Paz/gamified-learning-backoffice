package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

import java.util.Map;

/** Rule of the PAR-12 lives capacity (Skill Hub). */
final class LivesRules {

    /** Constants and static rules only: it must not be instantiated. */
    private LivesRules() {
    }

    /**
     * Requires integer {@code initialLives} and {@code maxLives} satisfying
     * {@code 0 <= initialLives <= maxLives}, both fitting a Java int.
     *
     * @param key parameter key
     * @param value new value
     * @throws InvalidParameterValueException if the value breaks the rule
     */
    static void validate(String key, Object value) {
        Map<String, Number> fields = ValueRulesSupport.requireObjectOfNumbers(key, value);
        double initial = ValueRulesSupport.requireField(key, fields, "initialLives");
        double max = ValueRulesSupport.requireField(key, fields, "maxLives");
        if (initial < 0 || max < 0 || initial > max
                || initial > Integer.MAX_VALUE || max > Integer.MAX_VALUE
                || initial != Math.floor(initial) || max != Math.floor(max)) {
            throw new InvalidParameterValueException(
                    ValueRulesSupport.VALUE_FOR + key + " must satisfy 0 <= initialLives <= maxLives (integers)");
        }
    }
}
