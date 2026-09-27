package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.ParameterAuditPayloadDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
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
import java.util.Map;
import java.util.Optional;

/**
 * Implementation of global parameter management and versioning use case (US-01).
 * Applies range validation rules, optimistic locking (@Version), immutable history,
 * and forward-only non-retroactivity (RF-CFG-04, RF-CFG-06).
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
     * Records the change event in the outbox, inside the transaction of the change (US-01 T4).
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
     * Updates a parameter, incrementing its version forward without retroactive changes.
     *
     * @param key parameter key (e.g. PAR-01)
     * @param request update payload with new value and reason
     * @param idempotencyKey idempotency key from header
     * @param actorId identifier of the actor performing the update (X-User-Id)
     * @return DTO with updated parameter value and version
     * @throws ParameterNotFoundException if the key does not exist
     * @throws InvalidParameterValueException if value violates domain constraints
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

        validateParameterValue(key, request.getValue());

        Integer previousVersion = parameter.getVersion();
        Object previousValue = parameter.getValue();

        parameter.setValue(request.getValue());
        parameter.setUpdatedBy(actorId);
        parameter.setUpdatedAt(LocalDateTime.now());

        // Entity persistence and flush so Hibernate updates the @Version before building history and outbox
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

    /**
     * Validates range limits and value structure according to the PARAMETROS.md catalog.
     */
    private void validateParameterValue(String key, Object value) {
        if (value == null) {
            throw new InvalidParameterValueException("Parameter value cannot be null");
        }

        switch (key) {
            case "PAR-04":
            case "PAR-05":
            case "PAR-10":
            case "PAR-11":
            case "PAR-19":
                validatePercentage(key, value);
                break;
            case "PAR-08":
            case "PAR-13":
            case "PAR-16":
            case "PAR-17":
            case "PAR-18":
                validatePositiveInteger(key, value);
                break;
            case "PAR-20":
                validateIntegerRange(key, value, 1, 168);
                break;
            case "PAR-22":
                validateIntegerRange(key, value, 1, 20);
                break;
            case "PAR-23":
                validateIntegerRange(key, value, 1, 120);
                break;
            case "PAR-15":
                validateNonBlankString(key, value);
                break;
            case "PAR-09":
                validateLevelCurve(key, value);
                break;
            case "PAR-01":
            case "PAR-02":
            case "PAR-14":
                validateMapStructure(key, value);
                break;
            default:
                break;
        }
    }

    private void validateNonBlankString(String key, Object value) {
        if (!(value instanceof String str) || str.trim().isEmpty()) {
            throw new InvalidParameterValueException("Value for " + key + " must be a non-blank string");
        }
    }

    private void validateIntegerRange(String key, Object value, int min, int max) {
        double num = requireNumeric(key, value);
        if (num < min || num > max || num != Math.floor(num)) {
            throw new InvalidParameterValueException(
                    "Value for " + key + " must be an integer between " + min + " and " + max);
        }
    }

    private void validatePercentage(String key, Object value) {
        double num = requireNumeric(key, value);
        if (num < 0 || num > 100 || num != Math.floor(num)) {
            throw new InvalidParameterValueException("Value for " + key + " must be an integer percentage between 0 and 100");
        }
    }

    private void validatePositiveInteger(String key, Object value) {
        double num = requireNumeric(key, value);
        if (num <= 0 || num > Integer.MAX_VALUE || num != Math.floor(num)) {
            throw new InvalidParameterValueException("Value for " + key + " must be an integer greater than 0");
        }
    }

    private void validateLevelCurve(String key, Object value) {
        if (value instanceof List<?> list) {
            if (list.isEmpty()) {
                throw new InvalidParameterValueException("Level curve (" + key + ") cannot be empty");
            }
        } else if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                throw new InvalidParameterValueException("Level curve (" + key + ") cannot be empty");
            }
        } else {
            throw new InvalidParameterValueException("Level curve (" + key + ") format must be an array or map of levels");
        }
    }

    private void validateMapStructure(String key, Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                throw new InvalidParameterValueException("Value structure for " + key + " cannot be empty");
            }
        } else {
            throw new InvalidParameterValueException("Value format for " + key + " must be a valid JSON object or map");
        }
    }

    private double requireNumeric(String key, Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        throw new InvalidParameterValueException("Data type for " + key + " must be numeric");
    }
}
