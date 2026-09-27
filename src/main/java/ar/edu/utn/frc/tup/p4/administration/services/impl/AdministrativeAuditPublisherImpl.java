package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.regex.Pattern;

/**
 * Writes administrative audit events to the outbox (S2 2.3). The shared
 * DomainEventOutbox wraps them in the six-field envelope with eventVersion.
 */
@Service
public class AdministrativeAuditPublisherImpl implements AdministrativeAuditPublisher {

    /** Topic shared with T01 when app.audit.topic is missing or blank. */
    public static final String DEFAULT_AUDIT_TOPIC = "identity.audit";

    /** Accepted shape of the action, which becomes the eventType. */
    private static final Pattern ACTION_FORMAT = Pattern.compile("^[A-Z][A-Z0-9_]*$");

    /** Shared transactional outbox of the Backoffice. */
    private final DomainEventOutbox domainEventOutbox;

    /** Kafka topic of the audit stream. */
    private final String auditTopic;

    /**
     * Receives the outbox and the configured audit topic.
     *
     * @param outbox shared transactional outbox
     * @param configuredTopic value of app.audit.topic
     */
    public AdministrativeAuditPublisherImpl(DomainEventOutbox outbox,
            @Value("${app.audit.topic:" + DEFAULT_AUDIT_TOPIC + "}") String configuredTopic) {
        this.domainEventOutbox = outbox;
        // A blank topic would make the outbox fall back to administration.events.
        this.auditTopic = StringUtils.hasText(configuredTopic) ? configuredTopic : DEFAULT_AUDIT_TOPIC;
    }

    /**
     * Joins the caller transaction, or opens one when there is none.
     *
     * @param event action, target, targetKey and actorId are mandatory
     */
    @Override
    @Transactional
    public void publish(AdministrativeAuditEventDto event) {
        validate(event);
        // The actor is the partition key, as in the PARAMETER_CHANGED audit
        // event: the actions of one actor keep their order in the stream.
        domainEventOutbox.append(OutboxEventRequestDto.builder()
                .aggregateType(event.getTarget())
                .aggregateId(event.getTargetKey())
                .partitionKey(event.getActorId())
                .eventType(event.getAction())
                .payload(event)
                .topic(auditTopic)
                .build());
    }

    /**
     * Rejects an event that cannot be routed or understood by T01.
     *
     * @param event audit event to check
     */
    private void validate(AdministrativeAuditEventDto event) {
        if (event == null) {
            throw new IllegalArgumentException("The audit event must not be null");
        }
        requireText(event.getAction(), "action");
        requireText(event.getTarget(), "target");
        requireText(event.getTargetKey(), "targetKey");
        requireText(event.getActorId(), "actorId");
        if (!ACTION_FORMAT.matcher(event.getAction()).matches()) {
            throw new IllegalArgumentException("The audit action must be in SCREAMING_SNAKE_CASE");
        }
    }

    /**
     * Fails when a mandatory field is null or blank.
     *
     * @param value field value
     * @param field field name for the message
     */
    private void requireText(String value, String field) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException("The audit event " + field + " must not be blank");
        }
    }
}
