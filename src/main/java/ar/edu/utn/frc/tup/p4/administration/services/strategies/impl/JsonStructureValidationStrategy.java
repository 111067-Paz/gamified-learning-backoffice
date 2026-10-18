package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationError;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.services.impl.StructureRules;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.StrategyValidationHelper;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ValidationErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Validation strategy for OBJECT/JSON_STRUCTURE parameter values (SL-02).
 * Validates JSON structures, required keys, property counts, numeric value bounds,
 * and relational constraints (e.g. initial_lives <= max_lives).
 */
@Component
public final class JsonStructureValidationStrategy implements ParameterValidationStrategy {

    /**
     * Default field name for validation error reports.
     */
    private static final String FIELD_NAME = "value";

    /**
     * Start of the messages that name the parameter.
     */
    private static final String VALUE_FOR = "Value for ";

    /**
     * Maximum percentage limit for tolerance dimension.
     */
    private static final double MAX_TOLERANCE_PERCENTAGE = 100.0;

    @Override
    public boolean supports(String valueType) {
        return "OBJECT".equalsIgnoreCase(valueType) || "JSON_STRUCTURE".equalsIgnoreCase(valueType);
    }

    @Override
    public ValidationResult validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            return ValidationResult.invalid(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.EMPTY_VALUE,
                    "Parameter value cannot be null for " + paramKey));
        }

        Map<String, Object> rules = StrategyValidationHelper.asMap(validationRules);
        List<ValidationError> errors = new ArrayList<>();

        if (value instanceof List<?>) {
            // Only a known rule reads a list (the level curve does)
            return applyRule(paramKey, value, rules, errors) ? resultOf(errors) : wrongType(paramKey, value);
        }
        if (!(value instanceof Map<?, ?> map)) {
            return wrongType(paramKey, value);
        }

        applyRule(paramKey, value, rules, errors);
        validatePropertyCount(paramKey, map, rules, errors);
        validateRequiredKeys(paramKey, map, rules, errors);
        validateNumericValues(paramKey, map, rules, errors);
        validateRelations(paramKey, map, rules, errors);

        return resultOf(errors);
    }

    private boolean applyRule(String paramKey, Object value, Map<String, Object> rules,
                              List<ValidationError> errors) {
        String ruleName = String.valueOf(rules.getOrDefault("rule", ""));
        if (ruleName.isBlank()) {
            return false;
        }
        try {
            StructureRules.validateByRule(ruleName, paramKey, value);
        } catch (BusinessRuleViolationException ex) {
            // getReason() is the plain text; getMessage() adds the status
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.BUSINESS_RULE_VIOLATION,
                    ex.getReason()));
        } catch (InvalidParameterValueException ex) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.RULE_VIOLATION,
                    ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            // Not a predefined canonical rule: only the declarative checks apply
            return false;
        }
        return true;
    }

    private ValidationResult resultOf(List<ValidationError> errors) {
        return errors.isEmpty() ? ValidationResult.valid() : ValidationResult.invalid(errors);
    }

    private ValidationResult wrongType(String paramKey, Object value) {
        return ValidationResult.invalid(new ValidationError(
                FIELD_NAME,
                ValidationErrorCode.WRONG_TYPE,
                VALUE_FOR + paramKey + " must be a JSON object/map, got: " + value.getClass().getSimpleName()));
    }

    private void validatePropertyCount(String paramKey, Map<?, ?> map, Map<String, Object> rules,
                                       List<ValidationError> errors) {
        Optional<Long> minProps = StrategyValidationHelper.extractLong(rules, "min_properties");
        if (minProps.isPresent() && map.size() < minProps.get()) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.OUT_OF_RANGE,
                    VALUE_FOR + paramKey + " requires at least " + minProps.get() + " properties, got: " + map.size()));
        }

        Optional<Long> maxProps = StrategyValidationHelper.extractLong(rules, "max_properties");
        if (maxProps.isPresent() && map.size() > maxProps.get()) {
            errors.add(new ValidationError(
                    FIELD_NAME,
                    ValidationErrorCode.OUT_OF_RANGE,
                    VALUE_FOR + paramKey + " allows at most " + maxProps.get() + " properties, got: " + map.size()));
        }
    }

    private void validateRequiredKeys(String paramKey, Map<?, ?> map, Map<String, Object> rules,
                                      List<ValidationError> errors) {
        List<String> requiredKeys = StrategyValidationHelper.extractStringList(rules, "required_keys");
        for (String reqKey : requiredKeys) {
            if (!map.containsKey(reqKey)) {
                errors.add(new ValidationError(
                        reqKey,
                        ValidationErrorCode.REQUIRED_FIELD_MISSING,
                        VALUE_FOR + paramKey + " is missing required key: '" + reqKey + "'"));
            }
        }
    }

    private void validateNumericValues(String paramKey, Map<?, ?> map, Map<String, Object> rules,
                                       List<ValidationError> errors) {
        Optional<Double> valueMin = StrategyValidationHelper.extractDouble(rules, "value_min");
        Optional<Double> valueMax = StrategyValidationHelper.extractDouble(rules, "value_max");

        if (valueMin.isEmpty() && valueMax.isEmpty()) {
            return;
        }

        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getValue() instanceof Number num)) {
                errors.add(new ValidationError(
                        String.valueOf(entry.getKey()),
                        ValidationErrorCode.WRONG_TYPE,
                        "Property '" + entry.getKey() + "' for " + paramKey + " must be a numeric value"));
                continue;
            }
            double val = num.doubleValue();
            if (valueMin.isPresent() && val < valueMin.get()) {
                errors.add(new ValidationError(
                        String.valueOf(entry.getKey()),
                        ValidationErrorCode.OUT_OF_RANGE,
                        "Property '" + entry.getKey() + "' for " + paramKey
                                + " must be greater than or equal to " + valueMin.get()));
            }
            if (valueMax.isPresent() && val > valueMax.get()) {
                errors.add(new ValidationError(
                        String.valueOf(entry.getKey()),
                        ValidationErrorCode.OUT_OF_RANGE,
                        "Property '" + entry.getKey() + "' for " + paramKey
                                + " must be less than or equal to " + valueMax.get()));
            }
        }
    }

    private void validateRelations(String paramKey, Map<?, ?> map, Map<String, Object> rules,
                                   List<ValidationError> errors) {
        Object relationObj = rules.get("relation");
        String relation = relationObj instanceof String s ? s : "";
        Object ruleObj = rules.get("rule");
        String rule = ruleObj instanceof String s ? s : "";

        if (relation.contains("initial_lives <= max_lives")
                || "lives".equalsIgnoreCase(relation)
                || "lives".equalsIgnoreCase(rule)
                || (map.containsKey("initial_lives") && map.containsKey("max_lives"))) {
            validateLivesRelation(paramKey, map, errors);
        }
        if (relation.contains("average <= dimension")
                || "tolerance".equalsIgnoreCase(relation)
                || "tolerance".equalsIgnoreCase(rule)
                || (map.containsKey("average") && map.containsKey("dimension"))) {
            validateToleranceRelation(paramKey, map, errors);
        }
    }

    private void validateLivesRelation(String paramKey, Map<?, ?> map, List<ValidationError> errors) {
        Object initialObj = map.get("initial_lives");
        Object maxObj = map.get("max_lives");

        if (!(initialObj instanceof Number initialNum) || !(maxObj instanceof Number maxNum)) {
            errors.add(new ValidationError(
                    "lives",
                    ValidationErrorCode.WRONG_TYPE,
                    "Properties initial_lives and max_lives for " + paramKey + " must be numbers"));
            return;
        }

        if (initialNum.doubleValue() != Math.floor(initialNum.doubleValue())
                || maxNum.doubleValue() != Math.floor(maxNum.doubleValue())) {
            errors.add(new ValidationError(
                    "lives",
                    ValidationErrorCode.NOT_WHOLE_NUMBER,
                    "Properties initial_lives and max_lives for " + paramKey + " must be whole numbers"));
            return;
        }

        double initial = initialNum.doubleValue();
        double max = maxNum.doubleValue();

        if (initial < 0 || max < 0 || initial > max) {
            errors.add(new ValidationError(
                    "lives",
                    ValidationErrorCode.INVALID_STRUCTURE,
                    VALUE_FOR + paramKey + " must satisfy 0 <= initial_lives <= max_lives"));
        }
    }

    private void validateToleranceRelation(String paramKey, Map<?, ?> map, List<ValidationError> errors) {
        Object avgObj = map.get("average");
        Object dimObj = map.get("dimension");

        if (!(avgObj instanceof Number avgNum) || !(dimObj instanceof Number dimNum)) {
            errors.add(new ValidationError(
                    "tolerance",
                    ValidationErrorCode.WRONG_TYPE,
                    "Properties average and dimension for " + paramKey + " must be numbers"));
            return;
        }

        double average = avgNum.doubleValue();
        double dimension = dimNum.doubleValue();

        if (average <= 0 || dimension <= 0 || average > dimension || dimension > MAX_TOLERANCE_PERCENTAGE) {
            errors.add(new ValidationError(
                    "tolerance",
                    ValidationErrorCode.INVALID_STRUCTURE,
                    VALUE_FOR + paramKey + " must satisfy 0 < average <= dimension <= " + (int) MAX_TOLERANCE_PERCENTAGE));
        }
    }
}

