package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.StrategyValidationHelper;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Validation strategy for STRING parameter values (SL-02).
 * Enforces text validity, non-blank default, length limits and optional regex patterns.
 */
@Component
public class StringValidationStrategy implements ParameterValidationStrategy {

    @Override
    public boolean supports(String valueType) {
        return "STRING".equalsIgnoreCase(valueType);
    }

    @Override
    public void validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            throw new InvalidParameterValueException("Parameter value cannot be null for " + paramKey);
        }

        if (!(value instanceof String str)) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be a text string, got: " + value.getClass().getSimpleName());
        }

        Map<String, Object> rules = StrategyValidationHelper.asMap(validationRules);

        boolean allowBlank = Boolean.TRUE.equals(rules.get("allow_blank"));
        if (!allowBlank && str.isBlank()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be a non-blank string");
        }

        Optional<Long> minLengthOpt = StrategyValidationHelper.extractLong(rules, "min_length");
        if (minLengthOpt.isPresent() && str.length() < minLengthOpt.get()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must have at least " + minLengthOpt.get() + " characters");
        }

        Optional<Long> maxLengthOpt = StrategyValidationHelper.extractLong(rules, "max_length");
        if (maxLengthOpt.isPresent() && str.length() > maxLengthOpt.get()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must not exceed " + maxLengthOpt.get() + " characters");
        }

        Object patternObj = rules.get("pattern");
        if (patternObj instanceof String patternStr && !patternStr.isBlank()) {
            if (!Pattern.compile(patternStr).matcher(str).matches()) {
                throw new InvalidParameterValueException(
                        "Value for " + paramKey + " does not match required pattern: " + patternStr);
            }
        }
    }
}
