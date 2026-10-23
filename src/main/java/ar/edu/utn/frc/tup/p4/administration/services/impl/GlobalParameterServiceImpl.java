package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GlobalParameterMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterRepository;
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

/**
 * Organization parameter management over a global catalog: range rules,
 * tenant-specific versions, immutable history and forward-only changes.
 */
@Service
@RequiredArgsConstructor
public class GlobalParameterServiceImpl implements GlobalParameterService {

    /**
     * Global parameter repository.
     */
    private final GlobalParameterRepository globalParameterRepository;

    /** Organization-specific parameter values. */
    private final OrganizationParameterRepository organizationParameterRepository;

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

    /**
     * Returns the full catalog of active global parameters.
     *
     * @return list of DTOs with the current parameters
     */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterResponseDto> findAll() {
        Optional<UUID> organizationId = OrganizationContext.organizationOrGlobalForService();
        List<GlobalParameter> parameters = globalParameterRepository.findAll();
        Map<String, OrganizationParameter> overrides = new LinkedHashMap<>();
        if (organizationId.isPresent()) {
            for (OrganizationParameter override
                    : organizationParameterRepository.findAllByOrganizationId(organizationId.get())) {
                overrides.put(override.getParamKey(), override);
            }
        }
        return parameters.stream()
                .map(parameter -> toResponse(parameter, overrides.get(parameter.getParamKey())))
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
        return toResponse(parameter, override);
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
        Object newValue = ParameterValueRules.normalize(key, request.getValue());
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
        publishAuditEvent(eventParameter, previousValue, actorId, organizationId);

        ParameterResponseDto response = toResponse(parameter, savedOverride);
        if (idempotencyKey != null) {
            idempotencyKeyGuard.remember(idempotencyKey, key, response, organizationId);
        }
        return response;
    }

    /**
     * Publishes the parameter change to the transactional audit outbox.
     * @param saved persisted parameter entity
     * @param previousValue value before the update
     * @param actorId actor identifier
     * @param organizationId owning organization
     */
    private void publishAuditEvent(GlobalParameter saved, Object previousValue, String actorId, UUID organizationId) {
        AdministrativeAuditEventDto auditPayload = AdministrativeAuditEventDto.builder()
                .action(AuditActions.PARAMETER_CHANGED)
                .target("OrganizationParameter")
                .targetKey(saved.getParamKey())
                .oldValue(previousValue == null ? null : toSnapshot(previousValue))
                .newValue(toSnapshot(saved.getValue()))
                .actorId(actorId)
                .actorRole("ADMIN")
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
