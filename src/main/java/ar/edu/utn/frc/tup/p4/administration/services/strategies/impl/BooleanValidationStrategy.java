package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import org.springframework.stereotype.Component;

/**
 * Validation strategy for BOOLEAN parameter values (SL-02).
 */
@Component
public class BooleanValidationStrategy implements ParameterValidationStrategy {

    @Override
    public boolean supports(String valueType) {
        return "BOOLEAN".equalsIgnoreCase(valueType);
    }

    @Override
    public void validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            throw new InvalidParameterValueException("Parameter value cannot be null for " + paramKey);
        }

        if (value instanceof Boolean) {
            return;
        }

        if (value instanceof String str) {
            String trimmed = str.trim();
            if ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed)) {
                return;
            }
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be a boolean (true/false), got: '" + str + "'");
        }

        throw new InvalidParameterValueException(
                "Value for " + paramKey + " must be a boolean, got: " + value.getClass().getSimpleName());
    }
}
