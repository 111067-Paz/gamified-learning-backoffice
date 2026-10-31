package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.events.ParameterDefinitionCreatedPayloadDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterDefinitionRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterDefinitionResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterCapability;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterCapabilityRepository;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterDefinitionService;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterValidationService;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Implementation of {@link ParameterDefinitionService} (SL-02).
 */
@Service
@RequiredArgsConstructor
public class ParameterDefinitionServiceImpl implements ParameterDefinitionService {

    /** Event type announced when a definition is created (S3-04). */
    public static final String DEFINITION_CREATED_EVENT_TYPE = AuditActions.PARAMETER_DEFINITION_CREATED;

    /** Aggregate type stored in the outbox row of the definition events. */
    public static final String AGGREGATE_TYPE = "ParameterDefinition";

    /** Version of the parameter value on creation. */
    private static final int INITIAL_VERSION = 1;

    /** Constraint serializing concurrent creation of a shared definition. */
    private static final String DEFINITION_PRIMARY_KEY = "parameter_definition_pkey";

    /** Persists assigned identifiers without merge or overwrite. */
    private final EntityManager entityManager;

    /**
     * Repository for accessing parameter definitions metadata.
     */
    private final ParameterDefinitionRepository parameterDefinitionRepository;

    /** Stores or describes parameterCapabilityRepository. */
    private final ParameterCapabilityRepository parameterCapabilityRepository;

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
     * Transactional outbox for the definition-created event.
     */
    private final DomainEventOutbox domainEventOutbox;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ParameterDefinitionResponseDto createDefinition(ParameterDefinitionRequestDto request, String actorId) {
        // The definition, its default and its history are shared by every organization.
        if (OrganizationContext.currentOrganizationId().isPresent()) {
            throw new BackofficeException(HttpStatus.FORBIDDEN,
                    "Parameter definitions are shared by every organization: only the platform creates them");
        }
        String key = request.getParamKey().trim();

        ParameterCapability offeredCapability = parameterCapabilityRepository
                .findByOwnerMicroserviceAndParamKey(request.getOwnerMicroservice().trim(), key)
                .filter(capability -> "OFFERED".equals(capability.getStatus())).orElse(null);
        if (offeredCapability != null && (!offeredCapability.getValueType().equals(request.getValueType())
                || !Objects.equals(offeredCapability.getValidationRules(), request.getValidationRules()))) {
            throw new BackofficeException(HttpStatus.BAD_REQUEST, BackofficeErrorCode.CAPABILITY_MISMATCH,
                    Map.of("param_key", key), "Parameter definition does not match the offered capability");
        }

        if (parameterDefinitionRepository.existsById(key) || globalParameterRepository.existsByParamKey(key)) {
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
                .origin(offeredCapability == null ? "MANUAL" : "DECLARED")
                .createdAt(nowUtc)
                .createdBy(actorId != null && !actorId.isBlank() ? actorId : "SYSTEM")
                .build();

        // Validate that the factory default value conforms to its own declared rules
        parameterValidationService.validateOrThrow(transientDef, request.getDefaultValue());

        ParameterDefinition saved;
        try {
            saved = transientDef;
            entityManager.persist(saved);
            parameterDefinitionRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            if (isDuplicateDefinitionKey(exception)) {
                throw new BackofficeException(HttpStatus.CONFLICT, BackofficeErrorCode.CONFLICT,
                        Map.of("param_key", key), "Parameter definition already exists: " + key, exception);
            }
            throw exception;
        }

        // Keep global_parameter and its history in sync with the new definition
        GlobalParameter globalParam = GlobalParameter.builder()
                .paramKey(key)
                .name(saved.getName())
                .description(saved.getDescription())
                .value(saved.getDefaultValue())
                .version(INITIAL_VERSION)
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
                .version(INITIAL_VERSION)
                .reason("Initial dynamic parameter definition creation")
                .updatedBy(saved.getCreatedBy())
                .updatedAt(saved.getCreatedAt())
                .build();
        globalParameterHistoryRepository.save(initialHistory);

        appendDefinitionCreatedEvent(saved);

        return enrich(saved);
    }

    private static boolean isDuplicateDefinitionKey(Throwable failure) {
        Throwable cause = failure;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation
                    && DEFINITION_PRIMARY_KEY.equals(violation.getConstraintName())) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterDefinitionResponseDto> getAllDefinitions() {
        // One query for every capability instead of one per definition.
        Map<String, ParameterCapability> capabilities = parameterCapabilityRepository.findAll().stream()
                .collect(Collectors.toMap(capability -> capabilityKey(capability.getOwnerMicroservice(),
                        capability.getParamKey()), capability -> capability, (first, second) -> first));
        return parameterDefinitionRepository.findAll().stream()
                .map(definition -> enrich(definition, capabilities.get(capabilityKey(
                        definition.getOwnerMicroservice(), definition.getParamKey()))))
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
        return enrich(definition);
    }

    /**
     * Stores the PARAMETER_DEFINITION_CREATED event in the outbox, inside the
     * creation transaction, keyed by the parameter key.
     *
     * @param saved definition just persisted
     */
    private void appendDefinitionCreatedEvent(ParameterDefinition saved) {
        ParameterDefinitionCreatedPayloadDto payload = ParameterDefinitionCreatedPayloadDto.builder()
                .paramKey(saved.getParamKey())
                .name(saved.getName())
                .description(saved.getDescription())
                .ownerMicroservice(saved.getOwnerMicroservice())
                .parameterType(saved.getParameterType())
                .valueType(saved.getValueType())
                .validationRules(saved.getValidationRules())
                .defaultValue(saved.getDefaultValue())
                .status(saved.getStatus())
                .version(INITIAL_VERSION)
                .createdAt(saved.getCreatedAt().truncatedTo(ChronoUnit.SECONDS).toInstant(ZoneOffset.UTC).toString())
                .createdBy(saved.getCreatedBy())
                .build();

        domainEventOutbox.append(OutboxEventRequestDto.builder()
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(saved.getParamKey())
                .partitionKey(saved.getParamKey())
                .eventType(DEFINITION_CREATED_EVENT_TYPE)
                .payload(payload)
                .build());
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
                .origin(entity.getOrigin())
                .build();
    }

    private ParameterDefinitionResponseDto enrich(ParameterDefinition definition) {
        return enrich(definition, parameterCapabilityRepository.findByOwnerMicroserviceAndParamKey(
                definition.getOwnerMicroservice(), definition.getParamKey()).orElse(null));
    }

    private ParameterDefinitionResponseDto enrich(ParameterDefinition definition, ParameterCapability capability) {
        ParameterDefinitionResponseDto response = mapToDto(definition);
        response.setDynamic(!definition.getParamKey().startsWith("PAR-") && !definition.getParamKey().startsWith("SYS-"));
        response.setDrift(false);
        if (capability != null) {
            response.setReadiness(capability.getReadiness());
            response.setDrift(capability.isDrift());
        }
        return response;
    }

    private static String capabilityKey(String owner, String paramKey) {
        return owner + "|" + paramKey;
    }
}
