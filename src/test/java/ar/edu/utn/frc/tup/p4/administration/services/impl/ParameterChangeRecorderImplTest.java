package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxStatus;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for ParameterChangeRecorderImpl (US-01 T4)")
class ParameterChangeRecorderImplTest {

    @Mock
    private OutboxMessageRepository outboxMessageRepository;

    private ObjectMapper objectMapper;

    private ParameterChangeRecorderImpl parameterChangeRecorder;

    private GlobalParameter savedParameter;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        parameterChangeRecorder = new ParameterChangeRecorderImpl(outboxMessageRepository, objectMapper);
        savedParameter = GlobalParameter.builder()
                .id(UUID.randomUUID())
                .paramKey("PAR-13")
                .value(5)
                .version(2)
                .updatedBy("usr-admin-1")
                .build();
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        MDC.clear();
    }

    @Test
    @DisplayName("record should save one PENDING outbox row keyed by the parameter key")
    void record_cambioValido_guardaFilaPendienteConClaveDelParametro() {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        OutboxMessage row = captor.getValue();
        assertEquals(OutboxStatus.PENDING, row.getStatus());
        assertEquals("GlobalParameter", row.getAggregateType());
        assertEquals("PAR-13", row.getAggregateId());
        assertEquals("PAR-13", row.getParamKey());
        assertEquals("GLOBAL_CONFIGURATION_CHANGED", row.getEventType());
        assertNotNull(row.getCreatedAt());
        assertNull(row.getPublishedAt());
        assertNull(row.getId());
    }

    @Test
    @DisplayName("record should serialize an envelope with exactly the six agreed fields")
    void record_cambioValido_serializaEnvelopeDeSeisCampos() throws JsonProcessingException {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode envelope = objectMapper.readTree(captor.getValue().getPayload());
        Set<String> fieldNames = new HashSet<>();
        envelope.fieldNames().forEachRemaining(fieldNames::add);
        assertEquals(
                Set.of("event_id", "event_type", "event_version", "timestamp", "producer", "payload"), fieldNames);
        assertEquals("GLOBAL_CONFIGURATION_CHANGED", envelope.get("event_type").asText());
        assertEquals(1, envelope.get("event_version").asInt());
        assertTrue(envelope.get("event_version").isInt());
        assertEquals("tema-12-backoffice-service", envelope.get("producer").asText());
        assertNotNull(UUID.fromString(envelope.get("event_id").asText()));
        assertNotNull(Instant.parse(envelope.get("timestamp").asText()));
    }

    @Test
    @DisplayName("record should put paramKey, value, version and previousVersion in the event payload")
    void record_cambioValido_incluyePayloadConClaveValorYVersiones() throws JsonProcessingException {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode payload = objectMapper.readTree(captor.getValue().getPayload()).get("payload");
        assertEquals("PAR-13", payload.get("param_key").asText());
        assertEquals(5, payload.get("value").asInt());
        assertEquals(2, payload.get("version").asInt());
        assertEquals(1, payload.get("previous_version").asInt());
    }

    @Test
    @DisplayName("record should publish exactly the payload agreed with Accounting (#164), nothing duplicated")
    void record_cambioValido_publicaSoloLosCamposAcordados() throws JsonProcessingException {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode payload = objectMapper.readTree(captor.getValue().getPayload()).get("payload");
        Set<String> fieldNames = new HashSet<>();
        payload.fieldNames().forEachRemaining(fieldNames::add);
        assertEquals(Set.of("param_key", "value", "version", "previous_version", "actor_id", "role",
                "correlation_id"), fieldNames);
        assertEquals("usr-admin-1", payload.get("actor_id").asText());
    }

    @Test
    @DisplayName("record should put the actor and its role in the event payload")
    void record_cambioValido_incluyeActorYRolEnElPayload() throws JsonProcessingException {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode payload = objectMapper.readTree(captor.getValue().getPayload()).get("payload");
        assertEquals("usr-admin-1", payload.get("actor_id").asText());
        assertEquals("ADMIN", payload.get("role").asText());
    }

    @Test
    @DisplayName("record should take the correlationId from the X-Request-Id header of the current request")
    void record_conRequestHttp_incluyeCorrelationIdDelHeader() throws JsonProcessingException {
        // GIVEN
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Request-Id", "req-123");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode payload = objectMapper.readTree(captor.getValue().getPayload()).get("payload");
        assertEquals("req-123", payload.get("correlation_id").asText());
    }

    @Test
    @DisplayName("record should serialize a null correlationId when there is no current request")
    void record_sinRequestHttp_serializaCorrelationIdNulo() throws JsonProcessingException {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode payload = objectMapper.readTree(captor.getValue().getPayload()).get("payload");
        assertTrue(payload.has("correlation_id"));
        assertTrue(payload.get("correlation_id").isNull());
    }

    @Test
    @DisplayName("record should serialize a null correlationId when the request has no X-Request-Id header")
    void record_requestSinHeader_serializaCorrelationIdNulo() throws JsonProcessingException {
        // GIVEN
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode payload = objectMapper.readTree(captor.getValue().getPayload()).get("payload");
        assertTrue(payload.get("correlation_id").isNull());
    }

    @Test
    @DisplayName("record should store the requestId and traceparent of the MDC in the outbox row (US-02 T11)")
    void record_conTrazaEnMdc_guardaRequestIdYTraceparentEnLaFila() {
        // GIVEN
        String traceparent = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        MDC.put(GatewayAuthenticationFilter.MDC_REQUEST_ID, "req-123");
        MDC.put(GatewayAuthenticationFilter.MDC_TRACEPARENT, traceparent);
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        assertEquals("req-123", captor.getValue().getRequestId());
        assertEquals(traceparent, captor.getValue().getTraceparent());
    }

    @Test
    @DisplayName("record should store only the requestId when the MDC has no traceparent (US-02 T11)")
    void record_mdcSoloConRequestId_guardaRequestIdYTraceparentNulo() {
        // GIVEN
        MDC.put(GatewayAuthenticationFilter.MDC_REQUEST_ID, "req-123");
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        assertEquals("req-123", captor.getValue().getRequestId());
        assertNull(captor.getValue().getTraceparent());
    }

    @Test
    @DisplayName("record should leave the trace columns null when the MDC has no trace (US-02 T11)")
    void record_sinTrazaEnMdc_dejaColumnasDeTrazaNulas() {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        assertNull(captor.getValue().getRequestId());
        assertNull(captor.getValue().getTraceparent());
    }

    @Test
    @DisplayName("record should keep the JSON structure of a composite value")
    void record_valorCompuesto_preservaEstructuraJson() throws JsonProcessingException {
        // GIVEN
        savedParameter.setValue(Map.of("FACIL", 100, "MEDIO", 250, "DIFICIL", 500));
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode value = objectMapper.readTree(captor.getValue().getPayload()).get("payload").get("value");
        assertTrue(value.isObject());
        assertEquals(250, value.get("MEDIO").asInt());
    }

    @Test
    @DisplayName("record should serialize a null previousVersion as JSON null on the first version")
    void record_primeraVersion_serializaVersionPreviaNula() throws JsonProcessingException {
        // GIVEN
        savedParameter.setVersion(1);
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, null);

        // THEN
        verify(outboxMessageRepository).save(captor.capture());
        JsonNode payload = objectMapper.readTree(captor.getValue().getPayload()).get("payload");
        assertEquals(1, payload.get("version").asInt());
        assertTrue(payload.get("previous_version").isNull());
    }

    @Test
    @DisplayName("record should generate a different eventId for every change")
    void record_dosCambios_generaEventIdsDistintos() throws JsonProcessingException {
        // GIVEN
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);

        // WHEN
        parameterChangeRecorder.record(savedParameter, 1);
        parameterChangeRecorder.record(savedParameter, 2);

        // THEN
        verify(outboxMessageRepository, times(2)).save(captor.capture());
        List<OutboxMessage> rows = captor.getAllValues();
        String firstEventId = objectMapper.readTree(rows.get(0).getPayload()).get("event_id").asText();
        String secondEventId = objectMapper.readTree(rows.get(1).getPayload()).get("event_id").asText();
        assertNotEquals(firstEventId, secondEventId);
    }

    @Test
    @DisplayName("record should throw IllegalArgumentException when the saved parameter is null")
    void record_parametroNulo_lanzaIllegalArgumentException() {
        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> parameterChangeRecorder.record(null, 1));
        verify(outboxMessageRepository, never()).save(any(OutboxMessage.class));
    }

    @Test
    @DisplayName("record should throw IllegalStateException and save nothing when the envelope cannot be serialized")
    void record_fallaSerializacion_lanzaIllegalStateExceptionYNoGuarda() throws JsonProcessingException {
        // GIVEN
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any())).thenThrow(new JsonProcessingException("boom") { });
        ParameterChangeRecorderImpl failingRecorder =
                new ParameterChangeRecorderImpl(outboxMessageRepository, failingMapper);

        // WHEN & THEN
        assertThrows(IllegalStateException.class, () -> failingRecorder.record(savedParameter, 1));
        verify(outboxMessageRepository, never()).save(any(OutboxMessage.class));
    }
}
