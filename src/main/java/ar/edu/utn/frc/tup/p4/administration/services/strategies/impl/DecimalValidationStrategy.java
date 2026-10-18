package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationError;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.StrategyValidationHelper;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ValidationErrorCode;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Validation strategy for DECIMAL parameter values (SL-02).
 * Enforces numeric validity, optional min/max boundaries and decimal scale.
 */
@Component
@NoArgsConstructor
public final class DecimalValidationStrategy implements ParameterValidationStrategy {

    /**
     * Default field name for validation error reports.
     */
    private static final String FIELD_NAME = "value";

    @Override
    public boolean supports(String valueType) {
        return "DECIMAL".equalsIgnoreCase(valueType);
    }

    @Override
    public ValidationResult validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            return ValidationResult.invalid(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.EMPTY_VALUE,
                    "Parameter value cannot be null for " + paramKey));
        }

        BigDecimal decimalValue;
        try {
            decimalValue = extractDecimal(paramKey, value);
        } catch (IllegalArgumentException e) {
            return ValidationResult.invalid(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.WRONG_TYPE,
                    e.getMessage()));
        }

        List<ValidationError> errors = new ArrayList<>();
        Map<String, Object> rules = StrategyValidationHelper.asMap(validationRules);

        Optional<Double> minOpt = StrategyValidationHelper.extractDouble(rules, "min");
        if (minOpt.isPresent() && decimalValue.compareTo(BigDecimal.valueOf(minOpt.get())) < 0) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.OUT_OF_RANGE,
                    StrategyValidationHelper.VALUE_FOR + paramKey
                            + " must be greater than or equal to " + minOpt.get()));
        }

        Optional<Double> maxOpt = StrategyValidationHelper.extractDouble(rules, "max");
        if (maxOpt.isPresent() && decimalValue.compareTo(BigDecimal.valueOf(maxOpt.get())) > 0) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.OUT_OF_RANGE,
                    StrategyValidationHelper.VALUE_FOR + paramKey
                            + " must be less than or equal to " + maxOpt.get()));
        }

        Optional<Long> maxScaleOpt = StrategyValidationHelper.extractLong(rules, "scale");
        if (maxScaleOpt.isPresent() && decimalValue.scale() > maxScaleOpt.get()) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.OUT_OF_RANGE,
                    StrategyValidationHelper.VALUE_FOR + paramKey
                            + " must not exceed " + maxScaleOpt.get() + " decimal places"));
        }

        return errors.isEmpty() ? ValidationResult.valid() : ValidationResult.invalid(errors);
    }

    private BigDecimal extractDecimal(String paramKey, Object value) {
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number number) {
            double doubleVal = number.doubleValue();
            if (Double.isNaN(doubleVal) || Double.isInfinite(doubleVal)) {
                throw new IllegalArgumentException(
                        StrategyValidationHelper.VALUE_FOR + paramKey
                                + " must be a finite decimal number, got: " + value);
            }
            return BigDecimal.valueOf(doubleVal);
        }
        if (value instanceof String str) {
            try {
                return new BigDecimal(str.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        StrategyValidationHelper.VALUE_FOR + paramKey
                                + " must be a valid decimal number, got: '" + str + "'", e);
            }
        }
        throw new IllegalArgumentException(
                StrategyValidationHelper.VALUE_FOR + paramKey
                        + " must be a decimal number, got: " + value.getClass().getSimpleName());
    }
}
