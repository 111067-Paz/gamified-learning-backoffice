package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterValidationService;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Implementation of {@link ParameterValidationService} leveraging Spring-managed
 * validation strategies (SL-02).
 */
@Service
@RequiredArgsConstructor
public class ParameterValidationServiceImpl implements ParameterValidationService {

    /**
     * Injected list of available parameter validation strategies.
     */
    private final List<ParameterValidationStrategy> strategies;

    /**
     * Repository for querying parameter definitions metadata.
     */
    private final ParameterDefinitionRepository parameterDefinitionRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    public ValidationResult validate(ParameterDefinition definition, Object value) {
        if (definition == null) {
            throw new IllegalArgumentException("Parameter definition cannot be null");
        }

        String valueType = definition.getValueType();
        ParameterValidationStrategy strategy = strategies.stream()
                .filter(s -> s.supports(valueType))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No validation strategy found for value type: " + valueType));

        return strategy.validate(definition.getParamKey(), value, definition.getValidationRules());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ValidationResult validate(String paramKey, Object value) {
        ParameterDefinition definition = parameterDefinitionRepository.findById(paramKey)
                .orElseThrow(() -> new ParameterNotFoundException(paramKey));

        return validate(definition, value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void validateOrThrow(ParameterDefinition definition, Object value) {
        ValidationResult result = validate(definition, value);
        if (!result.isValid()) {
            String message = result.getErrors().isEmpty()
                    ? "Invalid parameter value for " + definition.getParamKey()
                    : result.getErrors().get(0).getMessage();
            throw new InvalidParameterValueException(message);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void validateOrThrow(String paramKey, Object value) {
        ParameterDefinition definition = parameterDefinitionRepository.findById(paramKey)
                .orElseThrow(() -> new ParameterNotFoundException(paramKey));

        validateOrThrow(definition, value);
    }
}

