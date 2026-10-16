package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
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

    private final List<ParameterValidationStrategy> strategies;
    private final ParameterDefinitionRepository parameterDefinitionRepository;

    @Override
    public void validate(ParameterDefinition definition, Object value) {
        if (definition == null) {
            throw new IllegalArgumentException("Parameter definition cannot be null");
        }

        String valueType = definition.getValueType();
        ParameterValidationStrategy strategy = strategies.stream()
                .filter(s -> s.supports(valueType))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No validation strategy found for value type: " + valueType));

        strategy.validate(definition.getParamKey(), value, definition.getValidationRules());
    }

    @Override
    public void validate(String paramKey, Object value) {
        ParameterDefinition definition = parameterDefinitionRepository.findById(paramKey)
                .orElseThrow(() -> new ParameterNotFoundException(
                        "Parameter definition not found for key: " + paramKey));

        validate(definition, value);
    }
}
