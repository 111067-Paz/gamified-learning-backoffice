package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.repositories.OrganizationStatusRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/** Keeps a durable local view of organization lifecycle events from Users. */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizationLifecycleConsumer {

    /** Wire type of Users lifecycle envelopes. */
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() { };
    /** Users producer identity in the shared event contract. */
    private static final String USERS_PRODUCER = "tema-01-users-service";
    /** Status associated with each organization lifecycle event. */
    private static final Map<String, String> STATUS_BY_EVENT = Map.of(
            "ORGANIZATION_CREATED", "ACTIVE",
            "ORGANIZATION_SUSPENDED", "SUSPENDED",
            "ORGANIZATION_REACTIVATED", "ACTIVE");

    /** Mapper for the shared Kafka envelope. */
    private final ObjectMapper objectMapper;
    /** Durable organization lifecycle state. */
    private final OrganizationStatusRepository organizationStatusRepository;

    /**
     * Reads one event and updates the local state only when its identity agrees.
     * @param record Users Kafka record
     */
    @KafkaListener(topics = "${ingestion.topics.users-events:users.events}",
            groupId = "${ingestion.organization.consumer.group-id:backoffice-organization-status-v1}",
            properties = "auto.offset.reset=earliest")
    @Transactional
    public void onOrganizationEvent(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> envelope;
        try {
            envelope = objectMapper.readValue(record.value(), ENVELOPE_TYPE);
        } catch (JsonProcessingException exception) {
            log.warn("Ignored malformed Users lifecycle envelope at offset={}", record.offset());
            return;
        }
        String status = STATUS_BY_EVENT.get(envelope.eventType());
        if (status == null) {
            return;
        }
        JsonNode payload = envelope.payload();
        Header organizationHeader = record.headers().lastHeader("organization_id");
        String headerOrganization = organizationHeader == null || organizationHeader.value() == null
                ? null : new String(organizationHeader.value(), StandardCharsets.UTF_8);
        if (!USERS_PRODUCER.equals(envelope.producer()) || envelope.eventVersion() != 1
                || envelope.organizationId() == null || envelope.timestamp() == null
                || payload == null || !payload.isObject()
                || !envelope.organizationId().toString().equals(payload.path("organization_id").asText())
                || !envelope.organizationId().toString().equals(record.key())
                || headerOrganization != null && !envelope.organizationId().toString().equals(headerOrganization)
                || !status.equals(payload.path("status").asText())) {
            log.warn("Ignored inconsistent organization lifecycle event at offset={}", record.offset());
            return;
        }
        UUID organizationId = envelope.organizationId();
        organizationStatusRepository.apply(organizationId, status, envelope.timestamp());
    }
}
