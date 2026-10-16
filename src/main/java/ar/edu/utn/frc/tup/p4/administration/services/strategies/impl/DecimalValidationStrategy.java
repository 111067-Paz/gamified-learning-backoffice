package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.StrategyValidationHelper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * Validation strategy for DECIMAL parameter values (SL-02).
 * Enforces numeric validity, optional min/max boundaries and decimal scale.
 */
@Component
public class DecimalValidationStrategy implements ParameterValidationStrategy {

    @Override
    public boolean supports(String valueType) {
        return "DECIMAL".equalsIgnoreCase(valueType);
    }

    @Override
    public void validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            throw new InvalidParameterValueException("Parameter value cannot be null for " + paramKey);
        }

        BigDecimal decimalValue = extractDecimal(paramKey, value);

        Map<String, Object> rules = StrategyValidationHelper.asMap(validationRules);

        Optional<Double> minOpt = StrategyValidationHelper.extractDouble(rules, "min");
        if (minOpt.isPresent() && decimalValue.compareTo(BigDecimal.valueOf(minOpt.get())) < 0) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be greater than or equal to " + minOpt.get());
        }

        Optional<Double> maxOpt = StrategyValidationHelper.extractDouble(rules, "max");
        if (maxOpt.isPresent() && decimalValue.compareTo(BigDecimal.valueOf(maxOpt.get())) > 0) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be less than or equal to " + maxOpt.get());
        }

        Optional<Long> maxScaleOpt = StrategyValidationHelper.extractLong(rules, "scale");
        if (maxScaleOpt.isPresent() && decimalValue.scale() > maxScaleOpt.get()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must not exceed " + maxScaleOpt.get() + " decimal places");
        }
    }

    private BigDecimal extractDecimal(String paramKey, Object value) {
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number number) {
            double doubleVal = number.doubleValue();
            if (Double.isNaN(doubleVal) || Double.isInfinite(doubleVal)) {
                throw new InvalidParameterValueException(
                        "Value for " + paramKey + " must be a finite decimal number, got: " + value);
            }
            return BigDecimal.valueOf(doubleVal);
        }
        if (value instanceof String str) {
            try {
                return new BigDecimal(str.trim());
            } catch (NumberFormatException e) {
                throw new InvalidParameterValueException(
                        "Value for " + paramKey + " must be a valid decimal number, got: '" + str + "'");
            }
        }
        throw new InvalidParameterValueException(
                "Value for " + paramKey + " must be a decimal number, got: " + value.getClass().getSimpleName());
    }
}
