package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.IdempotencyKey;
import ar.edu.utn.frc.tup.p4.administration.repositories.IdempotencyKeyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for IdempotencyKeyGuard (US-01 T12)")
class IdempotencyKeyGuardTest {

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private IdempotencyKeyGuard idempotencyKeyGuard;

    @Test
    @DisplayName("findCached should return the response when the key exists and has not expired (TTL 24h)")
    void findCached_claveVigente_devuelveRespuestaDeserializada() throws Exception {
        // GIVEN: a key used 1 hour ago (within the 24h TTL)
        String idempotencyKey = "uuid-idem-1";
        ParameterResponseDto respuestaOriginal = ParameterResponseDto.builder()
                .key("PAR-13").value(99).version(7).build();
        IdempotencyKey entrada = IdempotencyKey.builder()
                .id(idempotencyKey)
                .paramKey("PAR-13")
                .responseBody(new ObjectMapper().writeValueAsString(respuestaOriginal))
                .createdAt(LocalDateTime.now().minusHours(1))
                .build();
        when(idempotencyKeyRepository.findById(idempotencyKey)).thenReturn(Optional.of(entrada));

        // WHEN
        Optional<ParameterResponseDto> result = idempotencyKeyGuard.findCached(idempotencyKey);

        // THEN
        assertTrue(result.isPresent());
        assertEquals(99, result.get().getValue());
        assertEquals(7, result.get().getVersion());
    }

    @Test
    @DisplayName("findCached should return empty when the key has expired (more than 24h)")
    void findCached_claveVencida_devuelveVacio() throws Exception {
        // GIVEN: a key used 25 hours ago (past the 24h TTL)
        String idempotencyKey = "uuid-idem-2";
        ParameterResponseDto respuestaVieja = ParameterResponseDto.builder()
                .key("PAR-13").value(1).version(1).build();
        IdempotencyKey entrada = IdempotencyKey.builder()
                .id(idempotencyKey)
                .paramKey("PAR-13")
                .responseBody(new ObjectMapper().writeValueAsString(respuestaVieja))
                .createdAt(LocalDateTime.now().minusHours(25))
                .build();
        when(idempotencyKeyRepository.findById(idempotencyKey)).thenReturn(Optional.of(entrada));

        // WHEN
        Optional<ParameterResponseDto> result = idempotencyKeyGuard.findCached(idempotencyKey);

        // THEN
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("findCached should return empty when the key does not exist")
    void findCached_claveInexistente_devuelveVacio() {
        // GIVEN
        String idempotencyKey = "uuid-idem-inexistente";
        when(idempotencyKeyRepository.findById(idempotencyKey)).thenReturn(Optional.empty());

        // WHEN
        Optional<ParameterResponseDto> result = idempotencyKeyGuard.findCached(idempotencyKey);

        // THEN
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("remember should save the key with its paramKey and serialized response")
    void remember_guardaEntradaConIdParamKeyYRespuestaSerializada() {
        // GIVEN
        String idempotencyKey = "uuid-idem-nueva";
        String paramKey = "PAR-13";
        ParameterResponseDto response = ParameterResponseDto.builder()
                .key(paramKey).value(8).version(2).build();

        // WHEN
        idempotencyKeyGuard.remember(idempotencyKey, paramKey, response);

        // THEN
        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(idempotencyKeyRepository).save(captor.capture());
        IdempotencyKey guardada = captor.getValue();
        assertEquals(idempotencyKey, guardada.getId());
        assertEquals(paramKey, guardada.getParamKey());
        assertNotNull(guardada.getCreatedAt());
        assertTrue(guardada.getResponseBody().contains("\"value\":8"));
    }
}
