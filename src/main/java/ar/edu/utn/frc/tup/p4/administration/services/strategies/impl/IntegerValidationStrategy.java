package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationError;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.StrategyValidationHelper;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ValidationErrorCode;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Validation strategy for INTEGER parameter values (SL-02).
 * Enforces whole numbers and optional min/max boundaries.
 */
@Component
@NoArgsConstructor
public final class IntegerValidationStrategy implements ParameterValidationStrategy {

    /**
     * Default field name for validation error reports.
     */
    private static final String FIELD_NAME = "value";

    @Override
    public boolean supports(String valueType) {
        return "INTEGER".equalsIgnoreCase(valueType);
    }

    @Override
    public ValidationResult validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            return ValidationResult.invalid(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.EMPTY_VALUE,
                    "Parameter value cannot be null for " + paramKey));
        }

        Long actualNumber;
        try {
            actualNumber = extractWholeNumber(paramKey, value);
        } catch (NumberExtractionException e) {
            return ValidationResult.invalid(new ValidationError(FIELD_NAME, e.getErrorCode(), e.getMessage()));
        }

        List<ValidationError> errors = new ArrayList<>();
        Map<String, Object> rules = StrategyValidationHelper.asMap(validationRules);

        Optional<Long> minOpt = StrategyValidationHelper.extractLong(rules, "min");
        if (minOpt.isPresent() && actualNumber < minOpt.get()) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.OUT_OF_RANGE,
                    StrategyValidationHelper.VALUE_FOR + paramKey
                            + " must be greater than or equal to " + minOpt.get()));
        }

        Optional<Long> maxOpt = StrategyValidationHelper.extractLong(rules, "max");
        if (maxOpt.isPresent() && actualNumber > maxOpt.get()) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.OUT_OF_RANGE,
                    StrategyValidationHelper.VALUE_FOR + paramKey
                            + " must be less than or equal to " + maxOpt.get()));
        }

        return errors.isEmpty() ? ValidationResult.valid() : ValidationResult.invalid(errors);
    }

    private Long extractWholeNumber(String paramKey, Object value) {
        if (value instanceof Number number) {
            double doubleVal = number.doubleValue();
            if (Double.isNaN(doubleVal) || Double.isInfinite(doubleVal) || doubleVal != Math.floor(doubleVal)) {
                throw new NumberExtractionException(
                        ValidationErrorCode.NOT_WHOLE_NUMBER,
                        StrategyValidationHelper.VALUE_FOR + paramKey
                                + " must be a whole integer number, got: " + value);
            }
            return number.longValue();
        }
        throw new NumberExtractionException(
                ValidationErrorCode.WRONG_TYPE,
                StrategyValidationHelper.VALUE_FOR + paramKey
                        + " must be an integer number, got: " + value.getClass().getSimpleName());
    }

    /**
     * Signals a value that is not a whole number, with a stable error code.
     */
    private static final class NumberExtractionException extends RuntimeException {

        /**
         * Serialization version of this exception.
         */
        private static final long serialVersionUID = 1L;

        /**
         * Stable validation error code.
         */
        private final String errorCode;

        NumberExtractionException(String code, String message) {
            super(message);
            this.errorCode = code;
        }

        String getErrorCode() {
            return errorCode;
        }
    }
}
