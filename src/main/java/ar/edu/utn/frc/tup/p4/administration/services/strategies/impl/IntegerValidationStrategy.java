package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.StrategyValidationHelper;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Validation strategy for INTEGER parameter values (SL-02).
 * Enforces whole numbers and optional min/max boundaries.
 */
@Component
public class IntegerValidationStrategy implements ParameterValidationStrategy {

    @Override
    public boolean supports(String valueType) {
        return "INTEGER".equalsIgnoreCase(valueType);
    }

    @Override
    public void validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            throw new InvalidParameterValueException("Parameter value cannot be null for " + paramKey);
        }

        long actualNumber = extractWholeNumber(paramKey, value);

        Map<String, Object> rules = StrategyValidationHelper.asMap(validationRules);

        Optional<Long> minOpt = StrategyValidationHelper.extractLong(rules, "min");
        if (minOpt.isPresent() && actualNumber < minOpt.get()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be greater than or equal to " + minOpt.get());
        }

        Optional<Long> maxOpt = StrategyValidationHelper.extractLong(rules, "max");
        if (maxOpt.isPresent() && actualNumber > maxOpt.get()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be less than or equal to " + maxOpt.get());
        }
    }

    private long extractWholeNumber(String paramKey, Object value) {
        if (value instanceof Number number) {
            double doubleVal = number.doubleValue();
            if (Double.isNaN(doubleVal) || Double.isInfinite(doubleVal) || doubleVal != Math.floor(doubleVal)) {
                throw new InvalidParameterValueException(
                        "Value for " + paramKey + " must be a whole integer number, got: " + value);
            }
            return number.longValue();
        }
        if (value instanceof String str) {
            try {
                return Long.parseLong(str.trim());
            } catch (NumberFormatException e) {
                throw new InvalidParameterValueException(
                        "Value for " + paramKey + " must be an integer, got string: '" + str + "'");
            }
        }
        throw new InvalidParameterValueException(
                "Value for " + paramKey + " must be an integer number, got: " + value.getClass().getSimpleName());
    }
}
