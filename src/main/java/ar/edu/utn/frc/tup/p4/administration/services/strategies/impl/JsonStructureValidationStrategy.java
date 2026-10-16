package ar.edu.utn.frc.tup.p4.administration.services.strategies.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.StrategyValidationHelper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Validation strategy for OBJECT/JSON structured parameter values (SL-02).
 * Validates JSON structures, required keys, property counts, numeric value bounds,
 * and relational constraints (e.g. initial_lives <= max_lives).
 */
@Component
public class JsonStructureValidationStrategy implements ParameterValidationStrategy {

    @Override
    public boolean supports(String valueType) {
        return "OBJECT".equalsIgnoreCase(valueType);
    }

    @Override
    public void validate(String paramKey, Object value, Object validationRules) {
        if (value == null) {
            throw new InvalidParameterValueException("Parameter value cannot be null for " + paramKey);
        }

        if (!(value instanceof Map<?, ?> map)) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must be a JSON object/map, got: " + value.getClass().getSimpleName());
        }

        Map<String, Object> rules = StrategyValidationHelper.asMap(validationRules);

        validatePropertyCount(paramKey, map, rules);
        validateRequiredKeys(paramKey, map, rules);
        validateNumericValues(paramKey, map, rules);
        validateRelations(paramKey, map, rules);
    }

    private void validatePropertyCount(String paramKey, Map<?, ?> map, Map<String, Object> rules) {
        Optional<Long> minProps = StrategyValidationHelper.extractLong(rules, "min_properties");
        if (minProps.isPresent() && map.size() < minProps.get()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " requires at least " + minProps.get() + " properties, got: " + map.size());
        }

        Optional<Long> maxProps = StrategyValidationHelper.extractLong(rules, "max_properties");
        if (maxProps.isPresent() && map.size() > maxProps.get()) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " allows at most " + maxProps.get() + " properties, got: " + map.size());
        }
    }

    private void validateRequiredKeys(String paramKey, Map<?, ?> map, Map<String, Object> rules) {
        List<String> requiredKeys = StrategyValidationHelper.extractStringList(rules, "required_keys");
        for (String reqKey : requiredKeys) {
            if (!map.containsKey(reqKey)) {
                throw new InvalidParameterValueException(
                        "Value for " + paramKey + " is missing required key: '" + reqKey + "'");
            }
        }
    }

    private void validateNumericValues(String paramKey, Map<?, ?> map, Map<String, Object> rules) {
        Optional<Double> valueMin = StrategyValidationHelper.extractDouble(rules, "value_min");
        Optional<Double> valueMax = StrategyValidationHelper.extractDouble(rules, "value_max");

        if (valueMin.isEmpty() && valueMax.isEmpty()) {
            return;
        }

        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getValue() instanceof Number num) {
                double val = num.doubleValue();
                if (valueMin.isPresent() && val < valueMin.get()) {
                    throw new InvalidParameterValueException(
                            "Property '" + entry.getKey() + "' for " + paramKey
                                    + " must be greater than or equal to " + valueMin.get());
                }
                if (valueMax.isPresent() && val > valueMax.get()) {
                    throw new InvalidParameterValueException(
                            "Property '" + entry.getKey() + "' for " + paramKey
                                    + " must be less than or equal to " + valueMax.get());
                }
            }
        }
    }

    private void validateRelations(String paramKey, Map<?, ?> map, Map<String, Object> rules) {
        Object relationObj = rules.get("relation");
        String relation = relationObj instanceof String s ? s : "";

        if (relation.contains("initial_lives <= max_lives")
                || (map.containsKey("initial_lives") && map.containsKey("max_lives"))) {
            validateLivesRelation(paramKey, map);
        } else if (relation.contains("average <= dimension")
                || (map.containsKey("average") && map.containsKey("dimension"))) {
            validateToleranceRelation(paramKey, map);
        }
    }

    private void validateLivesRelation(String paramKey, Map<?, ?> map) {
        Object initialObj = map.get("initial_lives");
        Object maxObj = map.get("max_lives");

        if (!(initialObj instanceof Number initialNum) || !(maxObj instanceof Number maxNum)) {
            throw new InvalidParameterValueException(
                    "Properties initial_lives and max_lives for " + paramKey + " must be numbers");
        }

        long initial = initialNum.longValue();
        long max = maxNum.longValue();

        if (initial < 0 || max < 0 || initial > max) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must satisfy 0 <= initial_lives <= max_lives");
        }
    }

    private void validateToleranceRelation(String paramKey, Map<?, ?> map) {
        Object avgObj = map.get("average");
        Object dimObj = map.get("dimension");

        if (!(avgObj instanceof Number avgNum) || !(dimObj instanceof Number dimNum)) {
            throw new InvalidParameterValueException(
                    "Properties average and dimension for " + paramKey + " must be numbers");
        }

        double average = avgNum.doubleValue();
        double dimension = dimNum.doubleValue();

        if (average <= 0 || dimension <= 0 || average > dimension || dimension > 100) {
            throw new InvalidParameterValueException(
                    "Value for " + paramKey + " must satisfy 0 < average <= dimension <= 100");
        }
    }
}
