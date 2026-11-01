package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.repositories.OrganizationStatusRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.administration.services.impl.EmailDomainRules;
import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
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
import java.util.List;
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
    /** Lifecycle event that carries the organization email domains. */
    private static final String ORGANIZATION_CREATED = "ORGANIZATION_CREATED";
    /** Camel case key of the allowed email domains in the creation payload. */
    private static final String ALLOWED_EMAIL_DOMAINS = "allowedEmailDomains";
    /** Snake case key of the allowed email domains in the creation payload. */
    private static final String ALLOWED_EMAIL_DOMAINS_SNAKE = "allowed_email_domains";
    /** Status associated with each organization lifecycle event. */
    private static final Map<String, String> STATUS_BY_EVENT = Map.of(
            "ORGANIZATION_CREATED", "ACTIVE",
            "ORGANIZATION_SUSPENDED", "SUSPENDED",
            "ORGANIZATION_REACTIVATED", "ACTIVE");

    /** Mapper for the shared Kafka envelope. */
    private final ObjectMapper objectMapper;
    /** Durable organization lifecycle state. */
    private final OrganizationStatusRepository organizationStatusRepository;
    /** Idempotently seeds organization email-domain settings. */
    private final GlobalParameterService globalParameterService;
    /** Routes malformed lifecycle events to the topic DLT. */
    private final DeadLetterPublisher deadLetterPublisher;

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
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), "malformed lifecycle envelope");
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
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "inconsistent organization lifecycle event");
            return;
        }
        UUID organizationId = envelope.organizationId();
        if (ORGANIZATION_CREATED.equals(envelope.eventType())
                && !seedOrganizationDomains(record, payload, organizationId)) {
            return;
        }
        organizationStatusRepository.apply(organizationId, status, envelope.timestamp());
    }

    /**
     * Seeds PAR-26 from the domains of a creation event.
     *
     * @param record original Users record, forwarded to the DLT when invalid
     * @param payload lifecycle payload
     * @param organizationId organization that was created
     * @return true when the domains were seeded
     */
    private boolean seedOrganizationDomains(ConsumerRecord<String, String> record, JsonNode payload,
                                            UUID organizationId) {
        JsonNode domainsNode = payload.has(ALLOWED_EMAIL_DOMAINS)
                ? payload.get(ALLOWED_EMAIL_DOMAINS) : payload.get(ALLOWED_EMAIL_DOMAINS_SNAKE);
        if (domainsNode == null || !domainsNode.isArray()) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "allowed email domains are required as an array");
            return false;
        }
        for (JsonNode domainNode : domainsNode) {
            if (!domainNode.isTextual()) {
                deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                        "allowed email domains must contain strings");
                return false;
            }
        }
        List<String> domains = objectMapper.convertValue(domainsNode, new TypeReference<>() { });
        try {
            EmailDomainRules.validate("PAR-26", domains);
        } catch (InvalidParameterValueException exception) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "allowed email domains violate PAR-26 rules");
            return false;
        }
        globalParameterService.initializeOrganizationDomains(organizationId, domains);
        return true;
    }
}
