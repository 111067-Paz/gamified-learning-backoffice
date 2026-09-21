package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AuditKafkaEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.audit.ParameterAuditPayloadDto;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterAuditPublisher;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/**
 * Implementation of ParameterAuditPublisher to emit audit events to Kafka.
 */
@Service
@RequiredArgsConstructor
public class ParameterAuditPublisherImpl implements ParameterAuditPublisher {

    /**
     * Logger instance.
     */
    private static final Logger LOG = LoggerFactory.getLogger(ParameterAuditPublisherImpl.class);

    /**
     * Destination Kafka topic for audit records according
     * to cross-team contract.
     */
    public static final String TOPIC_AUDIT_EVENTS = "audit.events";

    /**
     * Standard event type name.
     */
    public static final String EVENT_TYPE_PARAMETER_CHANGED = "PARAMETER_CHANGED";

    /**
     * Canonical producer name.
     */
    public static final String PRODUCER_NAME = "backoffice-service";

    /**
     * KafkaTemplate dependency injected via constructor.
     */
    private final KafkaTemplate<String, String> kafkaTemplate;

    /**
     * JSON mapper used to serialize the event envelope into a JSON string.
     */
    private final ObjectMapper objectMapper;

    /**
     * Publishes a ParameterChanged audit event to the
     * audit.events topic in Kafka.
     *
     * @param payload parameter change details
     * @param traceparent distributed trace header value
     * @param requestId HTTP request identifier for correlation
     */
    @Override
    public void publishParameterChangedAudit(ParameterAuditPayloadDto payload, String traceparent, String requestId) {
        if (payload == null) {
            throw new IllegalArgumentException("Payload must not be null");
        }

        String eventId = UUID.randomUUID().toString();
        String timestamp = Instant.now().toString();

        AuditKafkaEventDto<ParameterAuditPayloadDto> event = AuditKafkaEventDto.<ParameterAuditPayloadDto>builder()
                .eventId(eventId)
                .eventType(EVENT_TYPE_PARAMETER_CHANGED)
                .eventVersion(1)
                .timestamp(timestamp)
                .producer(PRODUCER_NAME)
                .payload(payload)
                .build();

        String eventJson;
        try {
            eventJson = objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize audit event to JSON", e);
        }

        String partitionKey = payload.getActorId();
        ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC_AUDIT_EVENTS, partitionKey, eventJson);

        if (traceparent != null && !traceparent.isBlank()) {
            record.headers().add("traceparent", traceparent.getBytes(StandardCharsets.UTF_8));
        }
        if (requestId != null && !requestId.isBlank()) {
            record.headers().add("X-Request-Id", requestId.getBytes(StandardCharsets.UTF_8));
        }
        if (payload.getActorId() != null && !payload.getActorId().isBlank()) {
            record.headers().add("actorId", payload.getActorId().getBytes(StandardCharsets.UTF_8));
        }
        if (payload.getActorRole() != null && !payload.getActorRole().isBlank()) {
            record.headers().add("role", payload.getActorRole().getBytes(StandardCharsets.UTF_8));
        }

        LOG.info("Publishing audit event {} to topic {} for actorId {}",
                eventId, TOPIC_AUDIT_EVENTS, partitionKey);

        kafkaTemplate.send(record);
    }
}
