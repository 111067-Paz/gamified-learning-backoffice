package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.ParameterAuditPayloadDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GlobalParameterMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterChangeRecorder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Global parameter management and versioning (US-01): range rules,
 * optimistic locking (@Version), immutable history and forward-only,
 * non-retroactive changes (RF-CFG-04, RF-CFG-06).
 */
@Service
@RequiredArgsConstructor
public class GlobalParameterServiceImpl implements GlobalParameterService {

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
     * Publishes parameter change audit events to Kafka for Tema 01 (US-01 T11).
     */
    private final ParameterAuditPublisher parameterAuditPublisher;

    /**
     * Returns the full catalog of active global parameters.
     *
     * @return list of DTOs with the current parameters
     */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterResponseDto> findAll() {
        List<GlobalParameter> parameters = globalParameterRepository.findAll();
        return parameters.stream()
                .map(parameterMapper::toDto)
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
        return parameterMapper.toDto(parameter);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ParameterResponseDto update(String key, UpdateParameterRequestDto request, String idempotencyKey,
                                       String actorId) {
        Optional<ParameterResponseDto> cached = idempotencyKeyGuard.findCached(idempotencyKey);
        if (cached.isPresent()) {
            return cached.get();
        }

        GlobalParameter parameter = globalParameterRepository.findByParamKey(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));

        ParameterValueRules.validate(key, request.getValue());

        Integer previousVersion = parameter.getVersion();
        Object previousValue = parameter.getValue();

        parameter.setValue(request.getValue());
        parameter.setUpdatedBy(actorId);
        parameter.setUpdatedAt(LocalDateTime.now());

        // Flush so Hibernate bumps @Version before building history and outbox.
        GlobalParameter saved = globalParameterRepository.saveAndFlush(parameter);

        // Immutable history record with reason (CA1)
        GlobalParameterHistory history = GlobalParameterHistory.builder()
                .paramKey(saved.getParamKey())
                .value(saved.getValue())
                .version(saved.getVersion())
                .reason(request.getReason())
                .updatedBy(actorId)
                .updatedAt(saved.getUpdatedAt())
                .build();
        globalParameterHistoryRepository.save(history);

        // Outbox and cross-team audit in the same transaction
        parameterChangeRecorder.record(saved, previousVersion);
        publishAuditEvent(saved, previousValue, actorId);

        ParameterResponseDto response = parameterMapper.toDto(saved);
        idempotencyKeyGuard.remember(idempotencyKey, key, response);
        return response;
    }

    /**
     * Emits the parameter changed audit event towards Tema 01.
     *
     * @param saved the saved parameter entity
     * @param previousValue the value prior to update
     * @param actorId identifier of the actor
     */
    private void publishAuditEvent(GlobalParameter saved, Object previousValue, String actorId) {
        ParameterAuditPayloadDto auditPayload = ParameterAuditPayloadDto.builder()
                .action("UPDATE")
                .target("GlobalParameter")
                .targetKey(saved.getParamKey())
                .oldValue(previousValue)
                .newValue(saved.getValue())
                .version(saved.getVersion())
                .actorId(actorId)
                .actorRole("ADMIN")
                .build();

        String traceparent = null;
        String requestId = null;
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (requestAttributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest httpRequest = servletAttributes.getRequest();
            traceparent = httpRequest.getHeader("traceparent");
            requestId = httpRequest.getHeader("X-Request-Id");
            auditPayload.setClientIp(httpRequest.getRemoteAddr());
        }

        parameterAuditPublisher.publishParameterChangedAudit(auditPayload, traceparent, requestId);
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
