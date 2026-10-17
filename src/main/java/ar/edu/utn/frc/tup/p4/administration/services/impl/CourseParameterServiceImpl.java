package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GlobalParameterMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.CourseParameterService;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Implementation of {@link CourseParameterService} (S3-05). Reuses the validation strategies
 * through {@link ParameterValidationService} instead of duplicating them.
 */
@Service
@RequiredArgsConstructor
public class CourseParameterServiceImpl implements CourseParameterService {

    /** Classification of the parameters a cohort may override. */
    private static final String COURSE_TYPE = "COURSE";

    /** Repository of parameter definitions. */
    private final ParameterDefinitionRepository parameterDefinitionRepository;

    /** Repository of current global values. */
    private final GlobalParameterRepository globalParameterRepository;

    /** Maps entities to response DTOs. */
    private final GlobalParameterMapper parameterMapper;

    /** Strategy-based value validation. */
    private final ParameterValidationService parameterValidationService;

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterResponseDto> getCourseDefaults() {
        List<ParameterDefinition> definitions = parameterDefinitionRepository.findByParameterType(COURSE_TYPE);
        List<String> keys = definitions.stream().map(ParameterDefinition::getParamKey).toList();
        Map<String, GlobalParameter> globalsByKey = globalParameterRepository.findByParamKeyIn(keys).stream()
                .collect(Collectors.toMap(GlobalParameter::getParamKey, Function.identity()));

        return definitions.stream()
                .filter(definition -> globalsByKey.containsKey(definition.getParamKey()))
                .map(definition -> toCourseDefault(definition, globalsByKey.get(definition.getParamKey())))
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public ParameterResponseDto getCourseDefault(String paramKey) {
        ParameterDefinition definition = findCourseDefinition(paramKey);
        GlobalParameter global = globalParameterRepository.findByParamKey(paramKey)
                .orElseThrow(() -> new ParameterNotFoundException(paramKey));
        return toCourseDefault(definition, global);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public ValidationResult validateCourseOverride(String paramKey, Object value) {
        ParameterDefinition definition = findCourseDefinition(paramKey);
        ValidationResult result = parameterValidationService.validate(definition, value);
        Integer globalVersion = globalParameterRepository.findByParamKey(paramKey)
                .map(GlobalParameter::getVersion)
                .orElse(null);

        return ValidationResult.builder()
                .valid(result.isValid())
                .errors(result.getErrors())
                .globalVersion(globalVersion)
                .build();
    }

    private ParameterDefinition findCourseDefinition(String paramKey) {
        return parameterDefinitionRepository.findById(paramKey)
                .filter(definition -> COURSE_TYPE.equals(definition.getParameterType()))
                .orElseThrow(() -> new ParameterNotFoundException(paramKey));
    }

    private ParameterResponseDto toCourseDefault(ParameterDefinition definition, GlobalParameter global) {
        ParameterResponseDto dto = parameterMapper.toDto(global);
        dto.setParameterType(definition.getParameterType());
        dto.setConstraints(definition.getValidationRules());
        return dto;
    }
}
