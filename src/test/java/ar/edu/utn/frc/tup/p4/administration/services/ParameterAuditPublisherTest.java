package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.ParameterAuditPayloadDto;
import ar.edu.utn.frc.tup.p4.administration.services.impl.ParameterAuditPublisherImpl;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import org.junit.jupiter.api.Tag;

/**
 * Unit tests for ParameterAuditPublisherImpl.
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
public class ParameterAuditPublisherTest {

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private ParameterAuditPublisherImpl publisher;

    @Captor
    private ArgumentCaptor<ProducerRecord<String, String>> recordCaptor;

    /**
     * Helper to read Kafka header string value.
     */
    private String getHeaderValue(ProducerRecord<String, String> record, String headerKey) {
        Header header = record.headers().lastHeader(headerKey);
        return header != null ? new String(header.value(), StandardCharsets.UTF_8) : null;
    }

    /**
     * Test publishing with complete valid data.
     */
    @Test
    @DisplayName("publishParameterChangedAudit publishes record with headers and partition key when data is valid")
    public void publishParameterChangedAudit_validData_publishesToAuditEventsWithHeadersAndActorIdKey() throws Exception {
        // GIVEN
        ParameterAuditPayloadDto payload = ParameterAuditPayloadDto.builder()
                .action("UPDATE")
                .target("GlobalParameter")
                .targetKey("xp_base_dificultad")
                .oldValue(Map.of("FACIL", 100))
                .newValue(Map.of("FACIL", 120))
                .version(2)
                .actorId("usr-admin-8831")
                .actorRole("ADMIN")
                .clientIp("192.168.1.50")
                .build();
        String traceparent = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        String requestId = "req-12345";

        // WHEN
        publisher.publishParameterChangedAudit(payload, traceparent, requestId);

        // THEN
        verify(kafkaTemplate).send(recordCaptor.capture());
        ProducerRecord<String, String> capturedRecord = recordCaptor.getValue();

        assertEquals(ParameterAuditPublisherImpl.TOPIC_AUDIT_EVENTS, capturedRecord.topic());
        assertEquals("identity.audit.events", capturedRecord.topic());
        assertEquals("usr-admin-8831", capturedRecord.key());
        assertEquals(traceparent, getHeaderValue(capturedRecord, "traceparent"));
        assertEquals(requestId, getHeaderValue(capturedRecord, "X-Request-Id"));
        assertNull(getHeaderValue(capturedRecord, "actorId"));
        assertNull(getHeaderValue(capturedRecord, "role"));

        assertNotNull(capturedRecord.value());
        JsonNode node = objectMapper.readTree(capturedRecord.value());

        assertEquals(ParameterAuditPublisherImpl.EVENT_TYPE_PARAMETER_CHANGED, node.get("eventType").asText());
        assertEquals("PARAMETER_CHANGED", node.get("eventType").asText());
        assertEquals(ParameterAuditPublisherImpl.PRODUCER_NAME, node.get("producer").asText());
        assertEquals("tema-12-backoffice-service", node.get("producer").asText());
        assertEquals(1, node.get("eventVersion").asInt());
        assertNotNull(node.get("eventId").asText());
        assertNotNull(node.get("timestamp").asText());
        assertEquals("UPDATE", node.get("payload").get("action").asText());
        assertEquals("GlobalParameter", node.get("payload").get("target").asText());
        assertEquals("xp_base_dificultad", node.get("payload").get("targetKey").asText());
    }

    /**
     * Test publishing when tracing headers are null or blank.
     */
    @Test
    @DisplayName("publishParameterChangedAudit publishes without optional tracing headers when they are null or blank")
    public void publishParameterChangedAudit_nullOrBlankHeaders_publishesWithoutOptionalHeaders() {
        // GIVEN
        ParameterAuditPayloadDto payload = ParameterAuditPayloadDto.builder()
                .action("UPDATE")
                .target("GlobalParameter")
                .targetKey("reintentos_max")
                .oldValue(3)
                .newValue(5)
                .version(2)
                .actorId("usr-admin-9999")
                .actorRole("ADMIN")
                .build();

        // WHEN
        publisher.publishParameterChangedAudit(payload, null, "   ");

        // THEN
        verify(kafkaTemplate).send(recordCaptor.capture());
        ProducerRecord<String, String> capturedRecord = recordCaptor.getValue();

        assertEquals(ParameterAuditPublisherImpl.TOPIC_AUDIT_EVENTS, capturedRecord.topic());
        assertEquals("identity.audit.events", capturedRecord.topic());
        assertEquals("usr-admin-9999", capturedRecord.key());
        assertNull(getHeaderValue(capturedRecord, "traceparent"));
        assertNull(getHeaderValue(capturedRecord, "X-Request-Id"));
        assertNull(getHeaderValue(capturedRecord, "actorId"));
        assertNull(getHeaderValue(capturedRecord, "role"));
    }

    /**
     * Test exception when payload is null.
     */
    @Test
    @DisplayName("publishParameterChangedAudit throws IllegalArgumentException when payload is null")
    public void publishParameterChangedAudit_nullPayload_throwsIllegalArgumentException() {
        // GIVEN
        ParameterAuditPayloadDto payload = null;

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () ->
                publisher.publishParameterChangedAudit(payload, null, null)
        );
    }
}
