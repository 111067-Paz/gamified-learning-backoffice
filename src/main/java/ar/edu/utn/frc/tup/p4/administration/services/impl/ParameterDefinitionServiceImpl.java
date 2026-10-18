package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterDefinitionRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterDefinitionResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterDefinitionService;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterValidationService;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Implementation of {@link ParameterDefinitionService} (SL-02).
 */
@Service
@RequiredArgsConstructor
public class ParameterDefinitionServiceImpl implements ParameterDefinitionService {

    /**
     * Repository for accessing parameter definitions metadata.
     */
    private final ParameterDefinitionRepository parameterDefinitionRepository;

    /**
     * Repository for accessing runtime global parameter entities.
     */
    private final GlobalParameterRepository globalParameterRepository;

    /**
     * Repository for writing immutable parameter history audits.
     */
    private final GlobalParameterHistoryRepository globalParameterHistoryRepository;

    /**
     * Engine for validating parameter candidate values against defined rules.
     */
    private final ParameterValidationService parameterValidationService;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ParameterDefinitionResponseDto createDefinition(ParameterDefinitionRequestDto request, String actorId) {
        String key = request.getParamKey().trim();

        if (parameterDefinitionRepository.existsById(key)) {
            throw new BackofficeException(HttpStatus.CONFLICT, "Parameter definition already exists: " + key);
        }

        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);

        ParameterDefinition transientDef = ParameterDefinition.builder()
                .paramKey(key)
                .name(request.getName().trim())
                .description(request.getDescription())
                .ownerMicroservice(request.getOwnerMicroservice().trim())
                .parameterType(request.getParameterType())
                .valueType(request.getValueType())
                .validationRules(request.getValidationRules())
                .defaultValue(request.getDefaultValue())
                .status("ACTIVE")
                .createdAt(nowUtc)
                .createdBy(actorId != null && !actorId.isBlank() ? actorId : "SYSTEM")
                .build();

        // Validate that the factory default value conforms to its own declared rules
        parameterValidationService.validateOrThrow(transientDef, request.getDefaultValue());

        ParameterDefinition saved = parameterDefinitionRepository.save(transientDef);

        // Keep runtime global_parameter table and its immutable history synchronized with new definition
        if (!globalParameterRepository.existsByParamKey(key)) {
            GlobalParameter globalParam = GlobalParameter.builder()
                    .paramKey(key)
                    .name(saved.getName())
                    .description(saved.getDescription())
                    .value(saved.getDefaultValue())
                    .version(1)
                    .status("CONFIRMED")
                    .valueType(saved.getValueType())
                    .consumers(extractShortConsumer(saved.getOwnerMicroservice()))
                    .parameterType(saved.getParameterType())
                    .updatedBy(saved.getCreatedBy())
                    .updatedAt(saved.getCreatedAt())
                    .build();
            globalParameterRepository.save(globalParam);

            GlobalParameterHistory initialHistory = GlobalParameterHistory.builder()
                    .paramKey(key)
                    .value(saved.getDefaultValue())
                    .version(1)
                    .reason("Initial dynamic parameter definition creation")
                    .updatedBy(saved.getCreatedBy())
                    .updatedAt(saved.getCreatedAt())
                    .build();
            globalParameterHistoryRepository.save(initialHistory);
        }

        return mapToDto(saved);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterDefinitionResponseDto> getAllDefinitions() {
        return parameterDefinitionRepository.findAll().stream()
                .map(this::mapToDto)
                .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public ParameterDefinitionResponseDto getDefinitionByKey(String paramKey) {
        ParameterDefinition definition = parameterDefinitionRepository.findById(paramKey)
                .orElseThrow(() -> new ParameterNotFoundException(paramKey));
        return mapToDto(definition);
    }

    private String extractShortConsumer(String owner) {
        if (owner == null) {
            return null;
        }
        int idx = owner.indexOf('_');
        return idx > 0 ? owner.substring(0, idx) : owner;
    }

    private ParameterDefinitionResponseDto mapToDto(ParameterDefinition entity) {
        return ParameterDefinitionResponseDto.builder()
                .paramKey(entity.getParamKey())
                .name(entity.getName())
                .description(entity.getDescription())
                .ownerMicroservice(entity.getOwnerMicroservice())
                .parameterType(entity.getParameterType())
                .valueType(entity.getValueType())
                .validationRules(entity.getValidationRules())
                .defaultValue(entity.getDefaultValue())
                .status(entity.getStatus())
                .createdAt(entity.getCreatedAt())
                .createdBy(entity.getCreatedBy())
                .build();
    }
}
