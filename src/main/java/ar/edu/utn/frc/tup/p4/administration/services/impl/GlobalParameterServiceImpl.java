package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterCapability;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GlobalParameterMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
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
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Global parameter management and versioning (US-01): range rules,
 * optimistic locking (@Version), immutable history and forward-only,
 * non-retroactive changes (RF-CFG-04, RF-CFG-06).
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

    /**
     * Global parameter history repository (US-01 CA1).
     */
    private final GlobalParameterHistoryRepository globalParameterHistoryRepository;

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
        List<GlobalParameter> parameters = globalParameterRepository.findAll().stream()
                .filter(parameter -> !SYSTEM_SETTING_PARAMETERS.contains(parameter.getParamKey()))
                .toList();
        // Every team polls this list: one query for the definitions and one
        // for the capabilities, instead of two per parameter.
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
                    return enrich(parameterMapper.toDto(parameter), definition, capability);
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
        GlobalParameter parameter = globalParameterRepository.findByParamKey(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));
        return enrich(parameterMapper.toDto(parameter));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ParameterResponseDto update(String key, UpdateParameterRequestDto request, String idempotencyKey,
                                       String actorId) {
        // Internal callers (system settings) send no Idempotency-Key and skip the cache.
        if (idempotencyKey != null) {
            Optional<ParameterResponseDto> cached = idempotencyKeyGuard.findCached(idempotencyKey);
            if (cached.isPresent()) {
                return cached.get();
            }
        }

        GlobalParameter parameter = globalParameterRepository.findByParamKey(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));

        // Whole decimals (1000.0) are written as integers before the checks.
        Optional<ParameterDefinition> definitionOpt = parameterDefinitionRepository.findById(key);
        String valueType = definitionOpt.map(ParameterDefinition::getValueType).orElse(null);
        Object newValue = ParameterValueRules.normalize(key, valueType, request.getValue());
        parameterValidationService.validateOrThrow(key, newValue);

        Object previousValue = parameter.getValue();

        parameter.setValue(newValue);
        if (request.getName() != null && !request.getName().isBlank()) {
            parameter.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            parameter.setDescription(request.getDescription().trim());
        }
        parameter.setUpdatedBy(actorId);
        // UTC, as the container runs: GET /audit reads this instant as UTC (FX-03).
        parameter.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));

        // Sync metadata with definition catalog when present
        if (definitionOpt.isPresent()) {
            ParameterDefinition definition = definitionOpt.get();
            if (request.getName() != null && !request.getName().isBlank()) {
                definition.setName(request.getName().trim());
            }
            if (request.getDescription() != null) {
                definition.setDescription(request.getDescription().trim());
            }
            parameterDefinitionRepository.save(definition);
        }

        // Flush so Hibernate bumps @Version before building history and outbox.
        GlobalParameter saved = globalParameterRepository.saveAndFlush(parameter);

        // Immutable history record with reason (CA1); an omitted reason becomes an empty
        // string because the column is NOT NULL (V7) and the reason is optional.
        GlobalParameterHistory history = GlobalParameterHistory.builder()
                .paramKey(saved.getParamKey())
                .value(saved.getValue())
                .version(saved.getVersion())
                .reason(request.getReason() == null ? "" : request.getReason().trim())
                .updatedBy(actorId)
                .updatedAt(saved.getUpdatedAt())
                .build();
        globalParameterHistoryRepository.save(history);

        // Outbox and cross-team audit in the same transaction
        parameterChangeRecorder.record(saved, previousValue);
        publishAuditEvent(AuditActions.PARAMETER_CHANGED, saved, previousValue, actorId);

        ParameterResponseDto response = enrich(parameterMapper.toDto(saved));
        if (idempotencyKey != null) {
            idempotencyKeyGuard.remember(idempotencyKey, key, response);
        }
        return response;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ParameterResponseDto deleteByKey(String key, String actorId) {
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

        parameterChangeRecorder.record(saved, previousValue);
        publishAuditEvent(AuditActions.PARAMETER_DELETED, saved, previousValue, actorId);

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

    private static String capabilityKey(String owner, String paramKey) {
        return owner + "|" + paramKey;
    }

    // Emits the parameter changed or deleted audit event towards
    // Tema 01 through the transactional outbox.
    private void publishAuditEvent(String action, GlobalParameter saved, Object previousValue, String actorId) {
        AdministrativeAuditEventDto auditPayload = AdministrativeAuditEventDto.builder()
                .action(action)
                .target(AUDIT_TARGET_GLOBAL_PARAMETER)
                .targetKey(saved.getParamKey())
                .oldValue(previousValue == null ? null : toSnapshot(previousValue))
                .newValue(toSnapshot(saved.getValue()))
                .actorId(actorId)
                .actorRole(ACTOR_ROLE_ADMIN)
                .build();

        administrativeAuditPublisher.publish(auditPayload);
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
        if (!globalParameterRepository.existsByParamKey(key)) {
            throw new ParameterNotFoundException(key);
        }
        List<GlobalParameterHistory> historyList =
                globalParameterHistoryRepository.findByParamKeyOrderByVersionAsc(key);

        List<ParameterHistoryResponseDto> result = new ArrayList<>();
        Object previousVal = null;
        for (GlobalParameterHistory entry : historyList) {
            result.add(parameterMapper.toHistoryDto(entry, previousVal));
            previousVal = entry.getValue();
        }
        Collections.reverse(result);
        return result;
    }
}
