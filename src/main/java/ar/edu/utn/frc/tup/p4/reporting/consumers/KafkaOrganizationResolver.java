package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.repositories.OrganizationStatusRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Resolves the organization in an event envelope or Kafka header.
 */
@Component
@RequiredArgsConstructor
public class KafkaOrganizationResolver {

    /** Kafka header carrying the event organization. */
    private static final String ORGANIZATION_HEADER = "organization_id";

    /** Users lifecycle status observed by this service. */
    private final OrganizationStatusRepository organizationStatusRepository;

    /**
     * Resolves the organization from the envelope and Kafka metadata.
     *
     * @param envelope event envelope
     * @param record Kafka record containing trusted headers
     * @return the envelope/header organization, or TUP for historic events
     */
    public UUID resolve(EventEnvelope<?> envelope, ConsumerRecord<?, ?> record) {
        UUID envelopeOrganization = envelope.organizationId();
        UUID headerOrganization = readHeader(record);
        if (envelopeOrganization != null && headerOrganization != null
                && !envelopeOrganization.equals(headerOrganization)) {
            throw new IllegalArgumentException("Event organization does not match its Kafka header");
        }
        UUID resolved = envelopeOrganization != null ? envelopeOrganization
                : headerOrganization == null ? OrganizationContext.TUP_ORGANIZATION_ID : headerOrganization;
        if (!organizationStatusRepository.isActive(resolved)) {
            throw new IllegalArgumentException("Event organization is unknown or suspended");
        }
        return resolved;
    }

    private UUID readHeader(ConsumerRecord<?, ?> record) {
        Header header = record.headers().lastHeader(ORGANIZATION_HEADER);
        if (header == null || header.value() == null) {
            return null;
        }
        String value = new String(header.value(), StandardCharsets.UTF_8).trim();
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Kafka organization header is invalid", exception);
        }
    }
}
