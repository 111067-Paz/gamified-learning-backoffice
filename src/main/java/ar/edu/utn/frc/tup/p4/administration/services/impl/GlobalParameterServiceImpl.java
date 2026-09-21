package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.ParameterAuditPayloadDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterChangeRecorder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * Implementación del caso de uso de gestión y versionado de parámetros globales (US-01).
 * Aplica reglas de validación de rangos, incremento atómico de versión y no retroactividad (RF-CFG-04, RF-CFG-06).
 */
@Service
@RequiredArgsConstructor
public class GlobalParameterServiceImpl implements GlobalParameterService {

    /**
     * Global parameter repository.
     */
    private final GlobalParameterRepository globalParameterRepository;

    /**
     * Mapper used to convert entities into response DTOs.
     */
    private final ModelMapper modelMapper;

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
     * Retorna el catálogo completo de parámetros vigentes.
     *
     * @return lista de DTOs con los parámetros actuales
     */
    @Override
    @Transactional(readOnly = true)
    public List<ParameterResponseDto> findAll() {
        List<GlobalParameter> parameters = globalParameterRepository.findAll();
        return parameters.stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * Retorna el valor y versión vigente de un parámetro por su clave (ej: PAR-01).
     *
     * @param key identificador del parámetro
     * @return DTO del parámetro solicitado
     * @throws NoSuchElementException si la clave no existe en el registro
     */
    @Override
    @Transactional(readOnly = true)
    public ParameterResponseDto findByKey(String key) {
        GlobalParameter parameter = globalParameterRepository.findByParamKey(key)
                .orElseThrow(() -> new NoSuchElementException("Parámetro no encontrado con la clave: " + key));
        return toDto(parameter);
    }

    /**
     * Modifica un parámetro creando una nueva versión y aplicando hacia adelante.
     *
     * @param key identificador del parámetro (ej: PAR-01)
     * @param request nuevo valor y motivo del cambio
     * @param idempotencyKey clave de idempotencia
     * @param actorId identificador del usuario que realiza la modificación (X-User-Id)
     * @return DTO con el valor y nueva versión resultante
     * @throws NoSuchElementException si la clave no existe
     * @throws IllegalArgumentException si el valor está fuera del rango permitido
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
                .orElseThrow(() -> new NoSuchElementException("Parámetro no encontrado con la clave: " + key));

        validateParameterValue(key, request.getValue());

        Integer previousVersion = parameter.getVersion();
        Object previousValue = parameter.getValue();
        parameter.setValue(request.getValue());
        parameter.setVersion(parameter.getVersion() != null ? parameter.getVersion() + 1 : 1);
        parameter.setUpdatedBy(actorId);
        parameter.setUpdatedAt(LocalDateTime.now());

        GlobalParameter saved = globalParameterRepository.save(parameter);
        parameterChangeRecorder.record(saved, previousVersion);
        publishAuditEvent(saved, previousValue, actorId);
        ParameterResponseDto response = toDto(saved);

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
     * Mapea una entidad GlobalParameter a su DTO de respuesta.
     */
    private ParameterResponseDto toDto(GlobalParameter entity) {
        ParameterResponseDto dto = modelMapper.map(entity, ParameterResponseDto.class);
        dto.setKey(entity.getParamKey());
        return dto;
    }

    /**
     * Valida límites de rango y estructura del nuevo valor según el catálogo PARAMETROS.md.
     */
    private void validateParameterValue(String key, Object value) {
        if (value == null) {
            throw new IllegalArgumentException("El valor del parámetro no puede ser nulo");
        }

        switch (key) {
            case "PAR-04":
            case "PAR-05":
            case "PAR-10":
            case "PAR-11":
                validatePercentage(key, value);
                break;
            case "PAR-08":
            case "PAR-13":
            case "PAR-16":
            case "PAR-17":
            case "PAR-18":
                validatePositiveInteger(key, value);
                break;
            case "PAR-01":
            case "PAR-02":
            case "PAR-09":
            case "PAR-14":
                validateMapStructure(key, value);
                break;
            default:
                break;
        }
    }

    private void validatePercentage(String key, Object value) {
        double num = extractDouble(key, value);
        if (num < 0 || num > 100) {
            throw new IllegalArgumentException("El valor para " + key + " debe ser un porcentaje entre 0 y 100");
        }
    }

    private void validatePositiveInteger(String key, Object value) {
        double num = extractDouble(key, value);
        if (num <= 0) {
            throw new IllegalArgumentException("El valor para " + key + " debe ser un número entero mayor a 0");
        }
    }

    private void validateMapStructure(String key, Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                throw new IllegalArgumentException("La estructura del valor para " + key + " no puede estar vacía");
            }
        } else if (!(value instanceof String)) {
            throw new IllegalArgumentException("El formato del valor para " + key + " debe ser un objeto o JSON válido");
        }
    }

    private double extractDouble(String key, Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String str) {
            try {
                return Double.parseDouble(str.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("El valor para " + key + " debe ser numérico");
            }
        }
        throw new IllegalArgumentException("El tipo de dato para " + key + " no es numérico");
    }
}
