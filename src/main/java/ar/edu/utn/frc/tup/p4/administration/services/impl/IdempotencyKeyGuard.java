package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.IdempotencyKey;
import ar.edu.utn.frc.tup.p4.administration.repositories.IdempotencyKeyRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Guarda y recupera la respuesta cacheada de una Idempotency-Key (US-01 T12).
 * Reenviar la misma clave dentro del TTL devuelve la respuesta original sin
 * volver a aplicar el cambio; la clave identifica la operacion, no valida el
 * contenido del reintento.
 */
@Component
@RequiredArgsConstructor
public class IdempotencyKeyGuard {

    /**
     * Tiempo de vida de una Idempotency-Key. Pasado este plazo, la clave se
     * considera vencida y un reenvio se procesa como un pedido nuevo.
     */
    private static final long TTL_HOURS = 24;

    /**
     * Repositorio de claves de idempotencia.
     */
    private final IdempotencyKeyRepository idempotencyKeyRepository;

    /**
     * Mapper JSON usado para serializar/deserializar la respuesta cacheada.
     */
    private final ObjectMapper objectMapper;

    /**
     * Busca una Idempotency-Key ya registrada y vigente (dentro del TTL) y devuelve la
     * respuesta que se genero la primera vez.
     *
     * @param idempotencyKey clave de idempotencia recibida en el header
     * @return la respuesta cacheada si la clave existe y no vencio;
     *     vacio en caso contrario
     */
    public Optional<ParameterResponseDto> findCached(String idempotencyKey) {
        return idempotencyKeyRepository.findById(idempotencyKey)
                .filter(entry -> entry.getCreatedAt().plusHours(TTL_HOURS).isAfter(LocalDateTime.now()))
                .map(entry -> readResponse(entry.getResponseBody()));
    }

    /**
     * Persiste la Idempotency-Key junto con la respuesta generada.
     *
     * @param idempotencyKey clave de idempotencia recibida en el header
     * @param paramKey identificador del parametro modificado (ej: PAR-01)
     * @param response respuesta generada, a cachear
     */
    public void remember(String idempotencyKey, String paramKey, ParameterResponseDto response) {
        IdempotencyKey entry = IdempotencyKey.builder()
                .id(idempotencyKey)
                .paramKey(paramKey)
                .responseBody(writeResponse(response))
                .createdAt(LocalDateTime.now())
                .build();
        idempotencyKeyRepository.save(entry);
    }

    private String writeResponse(ParameterResponseDto response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo serializar la respuesta para la Idempotency-Key", e);
        }
    }

    private ParameterResponseDto readResponse(String responseBody) {
        try {
            return objectMapper.readValue(responseBody, ParameterResponseDto.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo leer la respuesta cacheada de la Idempotency-Key", e);
        }
    }
}
