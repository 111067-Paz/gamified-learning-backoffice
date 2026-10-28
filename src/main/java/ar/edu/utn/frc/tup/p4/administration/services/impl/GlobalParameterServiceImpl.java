package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterCapability;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GlobalParameterMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterCapabilityRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterChangeRecorder;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterValidationService;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Organization parameter management over a global catalog: range rules,
 * tenant-specific versions, immutable history and forward-only changes.
 */
@Service
@RequiredArgsConstructor
public class GlobalParameterServiceImpl implements GlobalParameterService {

    /**
     * Parameters edited through the system settings, so the catalog does not list
     * them twice: PAR-26 is the storage of SYS-06. They stay readable, writable and
     * versioned by key; only the catalog listing leaves them out.
     */
    static final Set<String> SYSTEM_SETTING_PARAMETERS =
            Set.of(INSTITUTIONAL_DOMAINS_PARAMETER);

    /**
     * Status for deprecated / soft-deleted parameters.
     */
    private static final String STATUS_DEPRECATED = "DEPRECATED";

    /**
     * Role of the actor performing parameter updates/deletions.
     */
    private static final String ACTOR_ROLE_ADMIN = "ADMIN";

    /**
     * Target entity name for audit events.
     */
    private static final String AUDIT_TARGET_GLOBAL_PARAMETER = "GlobalParameter";

    /**
     * Global parameter repository.
     */
    private final GlobalParameterRepository globalParameterRepository;

    /** Organization-specific parameter values. */
    private final OrganizationParameterRepository organizationParameterRepository;

    /** Global parameter history repository (logical deletion). */
    private final GlobalParameterHistoryRepository globalParameterHistoryRepository;

    /** Organization-specific parameter history. */
    private final OrganizationParameterHistoryRepository organizationParameterHistoryRepository;

    /**
     * Dedicated mapper for parameter entities and DTOs.
     */
    private final GlobalParameterMapper parameterMapper;

    /**
     * Idempotency-Key cache for the PUT endpoint (US-01 T12).
     */
    private final IdempotencyKeyGuard idempotencyKeyGuard;

    /**
     * Records the change event in the outbox, in the same transaction (US-01 T4).
     */
    private final ParameterChangeRecorder parameterChangeRecorder;

    /**
     * Publishes administrative actions to the
     * identity.audit.events stream through the
     * transactional outbox (S2 2.3).
     */
    private final AdministrativeAuditPublisher administrativeAuditPublisher;

    /**
     * Checks a new value against the definition of its key (SL-02).
     */
    private final ParameterValidationService parameterValidationService;

    /** Stores or describes parameterDefinitionRepository. */
    private final ParameterDefinitionRepository parameterDefinitionRepository;

    /** Stores or describes parameterCapabilityRepository. */
    private final ParameterCapabilityRepository parameterCapabilityRepository;

    /**
     * Returns the catalog of active global parameters, without the ones the
     * system settings edit ({@link #SYSTEM_SETTING_PARAMETERS}).
     *
     * @return list of DTOs with the current parameters
     */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterResponseDto> findAll() {
        Optional<UUID> organizationId = OrganizationContext.organizationOrGlobalForService();
        List<GlobalParameter> parameters = globalParameterRepository.findAll().stream()
                .filter(parameter -> !SYSTEM_SETTING_PARAMETERS.contains(parameter.getParamKey()))
                .toList();
        Map<String, OrganizationParameter> overrides = new LinkedHashMap<>();
        if (organizationId.isPresent()) {
            for (OrganizationParameter override
                    : organizationParameterRepository.findAllByOrganizationId(organizationId.get())) {
                overrides.put(override.getParamKey(), override);
            }
        }
        // Every team polls this list: one query for the definitions and one for the capabilities,
        // instead of two per parameter.
        Map<String, ParameterDefinition> definitions = parameterDefinitionRepository.findAll().stream()
                .collect(Collectors.toMap(ParameterDefinition::getParamKey, definition -> definition,
                        (first, second) -> first));
        Map<String, ParameterCapability> capabilities = parameterCapabilityRepository.findAll().stream()
                .collect(Collectors.toMap(capability -> capabilityKey(capability.getOwnerMicroservice(),
                        capability.getParamKey()), capability -> capability, (first, second) -> first));
        return parameters.stream()
                .map(parameter -> {
                    ParameterDefinition definition = definitions.get(parameter.getParamKey());
                    ParameterCapability capability = definition == null ? null
                            : capabilities.get(capabilityKey(definition.getOwnerMicroservice(),
                                    definition.getParamKey()));
                    return enrich(toResponse(parameter, overrides.get(parameter.getParamKey())),
                            definition, capability);
                })
                .toList();
    }

    /**
     * Returns the active value and version of a parameter by key (e.g. PAR-01).
     *
     * @param key parameter key
     * @return parameter response DTO
     * @throws ParameterNotFoundException if the key does not exist
     */
    @Override
    @Transactional(readOnly = true)
    public ParameterResponseDto findByKey(String key) {
        Optional<UUID> organizationId = OrganizationContext.organizationOrGlobalForService();
        GlobalParameter parameter = globalParameterRepository.findByParamKey(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));
        OrganizationParameter override = organizationId.flatMap(id -> organizationParameterRepository
                .findByOrganizationIdAndParamKey(id, key)).orElse(null);
        return enrich(toResponse(parameter, override));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ParameterResponseDto update(String key, UpdateParameterRequestDto request, String idempotencyKey,
                                       String actorId) {
        UUID organizationId = OrganizationContext.requireOrganizationId();
        if (idempotencyKey != null) {
            Optional<ParameterResponseDto> cached = idempotencyKeyGuard.findCached(idempotencyKey, organizationId);
            if (cached.isPresent()) {
                return cached.get();
            }
        }

        GlobalParameter parameter = globalParameterRepository.findDefinitionForUpdate(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));

        // Whole decimals (1000.0) are written as integers before the checks.
        Optional<ParameterDefinition> definitionOpt = parameterDefinitionRepository.findById(key);
        String valueType = definitionOpt.map(ParameterDefinition::getValueType).orElse(null);
        Object newValue = ParameterValueRules.normalize(key, valueType, request.getValue());
        parameterValidationService.validateOrThrow(key, newValue);

        OrganizationParameter override = organizationParameterRepository
                .findForUpdate(organizationId, key).orElse(null);
        Object previousValue = override == null ? parameter.getValue() : override.getValue();
        LocalDateTime updatedAt = LocalDateTime.now(ZoneOffset.UTC);
        int version = override == null ? parameter.getVersion() + 1 : override.getVersion() + 1;
        OrganizationParameter savedOverride = override == null
                ? OrganizationParameter.builder()
                        .organizationId(organizationId)
                        .paramKey(key)
                        .value(newValue)
                        .version(version)
                        .updatedBy(actorId)
                        .updatedAt(updatedAt)
                        .build()
                : updateOverride(override, newValue, version, actorId, updatedAt);
        savedOverride = organizationParameterRepository.saveAndFlush(savedOverride);

        syncDefinitionMetadata(parameter, definitionOpt, request);

        OrganizationParameterHistory history = OrganizationParameterHistory.builder()
                .organizationId(organizationId)
                .paramKey(savedOverride.getParamKey())
                .value(savedOverride.getValue())
                .version(savedOverride.getVersion())
                .reason(request.getReason() == null ? "" : request.getReason().trim())
                .updatedBy(actorId)
                .updatedAt(savedOverride.getUpdatedAt())
                .build();
        organizationParameterHistoryRepository.save(history);

        // Outbox and cross-team audit in the same transaction
        GlobalParameter eventParameter = eventParameter(parameter, savedOverride);
        parameterChangeRecorder.record(eventParameter, previousValue, organizationId);
        publishAuditEvent(AuditActions.PARAMETER_CHANGED, eventParameter, previousValue, actorId, organizationId);

        ParameterResponseDto response = enrich(toResponse(parameter, savedOverride));
        if (idempotencyKey != null) {
            idempotencyKeyGuard.remember(idempotencyKey, key, response, organizationId);
        }
        return response;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ParameterResponseDto deleteByKey(String key, String actorId) {
        UUID organizationId = OrganizationContext.requireOrganizationId();
        GlobalParameter parameter = globalParameterRepository.findByParamKey(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));

        Object previousValue = parameter.getValue();
        parameter.setStatus(STATUS_DEPRECATED);
        parameter.setUpdatedBy(actorId);
        parameter.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));

        parameterDefinitionRepository.findById(key).ifPresent(definition -> {
            definition.setStatus(STATUS_DEPRECATED);
            parameterDefinitionRepository.save(definition);
        });

        GlobalParameter saved = globalParameterRepository.saveAndFlush(parameter);

        GlobalParameterHistory history = GlobalParameterHistory.builder()
                .paramKey(saved.getParamKey())
                .value(saved.getValue())
                .version(saved.getVersion())
                .reason("DEPRECATED")
                .updatedBy(actorId)
                .updatedAt(saved.getUpdatedAt())
                .build();
        globalParameterHistoryRepository.save(history);

        parameterChangeRecorder.record(saved, previousValue, organizationId);
        publishAuditEvent(AuditActions.PARAMETER_DELETED, saved, previousValue, actorId, organizationId);

        return enrich(parameterMapper.toDto(saved));
    }

    private ParameterResponseDto enrich(ParameterResponseDto response) {
        if (response == null) {
            return null;
        }
        ParameterDefinition definition = parameterDefinitionRepository.findById(response.getKey()).orElse(null);
        ParameterCapability capability = definition == null ? null
                : parameterCapabilityRepository.findByOwnerMicroserviceAndParamKey(
                        definition.getOwnerMicroservice(), definition.getParamKey()).orElse(null);
        return enrich(response, definition, capability);
    }

    private ParameterResponseDto enrich(ParameterResponseDto response, ParameterDefinition definition,
            ParameterCapability capability) {
        if (response == null) {
            return null;
        }
        String key = response.getKey();
        response.setDynamic(!key.startsWith("PAR-") && !key.startsWith("SYS-"));
        if (definition == null) {
            return response;
        }
        response.setOwnerMicroservice(definition.getOwnerMicroservice());
        response.setOrigin(definition.getOrigin());
        response.setDrift(false);
        if (capability != null) {
            response.setReadiness(capability.getReadiness());
            response.setDrift(capability.isDrift());
        }
        return response;
    }

    /** Keeps the catalog name and description in step with the edit (shared metadata, not the value). */
    private void syncDefinitionMetadata(GlobalParameter parameter, Optional<ParameterDefinition> definitionOpt,
                                        UpdateParameterRequestDto request) {
        boolean hasName = request.getName() != null && !request.getName().isBlank();
        if (hasName) {
            parameter.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            parameter.setDescription(request.getDescription().trim());
        }
        if (definitionOpt.isPresent()) {
            ParameterDefinition definition = definitionOpt.get();
            if (hasName) {
                definition.setName(request.getName().trim());
            }
            if (request.getDescription() != null) {
                definition.setDescription(request.getDescription().trim());
            }
            parameterDefinitionRepository.save(definition);
        }
    }

    private static String capabilityKey(String owner, String paramKey) {
        return owner + "|" + paramKey;
    }

    /**
     * Publishes the parameter change or deletion to the transactional audit outbox.
     * @param action audit action
     * @param saved persisted parameter entity
     * @param previousValue value before the change
     * @param actorId actor identifier
     * @param organizationId owning organization
     */
    private void publishAuditEvent(String action, GlobalParameter saved, Object previousValue, String actorId,
                                   UUID organizationId) {
        AdministrativeAuditEventDto auditPayload = AdministrativeAuditEventDto.builder()
                .action(action)
                .target(AuditActions.PARAMETER_DELETED.equals(action)
                        ? AUDIT_TARGET_GLOBAL_PARAMETER : "OrganizationParameter")
                .targetKey(saved.getParamKey())
                .oldValue(previousValue == null ? null : toSnapshot(previousValue))
                .newValue(toSnapshot(saved.getValue()))
                .actorId(actorId)
                .actorRole(ACTOR_ROLE_ADMIN)
                .build();

        administrativeAuditPublisher.publish(auditPayload, organizationId);
    }

    /**
     * Converts a parameter value to a snapshot map
     * for the audit event.
     *
     * @param val parameter value
     * @return snapshot map, never null
     */
    private Map<String, Object> toSnapshot(Object val) {
        if (val == null) {
            return Collections.emptyMap();
        }
        if (val instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                result.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            return result;
        }
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("value", val);
        return snapshot;
    }

    /**
     * Returns the version change history for a given parameter key with diffs.
     *
     * @param key parameter key
     * @return list of history response DTOs ordered newest to oldest
     * @throws ParameterNotFoundException if the parameter does not exist
     */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterHistoryResponseDto> findHistoryByKey(String key) {
        UUID organizationId = OrganizationContext.requireOrganizationId();
        if (!globalParameterRepository.existsByParamKey(key)) {
            throw new ParameterNotFoundException(key);
        }
        List<OrganizationParameterHistory> historyList =
                organizationParameterHistoryRepository
                        .findAllByOrganizationIdAndParamKeyOrderByVersionAsc(organizationId, key);

        List<ParameterHistoryResponseDto> result = new ArrayList<>();
        GlobalParameter definition = globalParameterRepository.findByParamKey(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));
        Object previousVal = definition.getValue();
        for (OrganizationParameterHistory entry : historyList) {
            result.add(parameterMapper.toHistoryDto(entry, previousVal));
            previousVal = entry.getValue();
        }
        Collections.reverse(result);
        return result;
    }

    private OrganizationParameter updateOverride(OrganizationParameter override, Object value, int version,
                                                 String actorId, LocalDateTime updatedAt) {
        override.setValue(value);
        override.setVersion(version);
        override.setUpdatedBy(actorId);
        override.setUpdatedAt(updatedAt);
        return override;
    }

    private ParameterResponseDto toResponse(GlobalParameter parameter, OrganizationParameter override) {
        ParameterResponseDto response = parameterMapper.toDto(parameter);
        if (override != null) {
            response.setValue(override.getValue());
            response.setVersion(override.getVersion());
            response.setUpdatedAt(override.getUpdatedAt());
        }
        return response;
    }

    private GlobalParameter eventParameter(GlobalParameter definition, OrganizationParameter override) {
        return GlobalParameter.builder()
                .paramKey(definition.getParamKey())
                .value(override.getValue())
                .version(override.getVersion())
                .parameterType(definition.getParameterType())
                .updatedBy(override.getUpdatedBy())
                .updatedAt(override.getUpdatedAt())
                .build();
    }
}
