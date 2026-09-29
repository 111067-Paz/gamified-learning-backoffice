package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Writes administrative audit events to the outbox (S2 2.3). The shared
 * DomainEventOutbox wraps them in the six-field envelope with eventVersion.
 */
@Service
public class AdministrativeAuditPublisherImpl implements AdministrativeAuditPublisher {

    /** Topic shared with T01 when app.audit.topic is missing or blank. */
    public static final String DEFAULT_AUDIT_TOPIC = "identity.audit.events";

    /** Written instead of the value of a sensitive key. */
    public static final String MASK = "****";

    /** SCREAMING_SNAKE_CASE: words of A-Z/0-9 joined by single underscores. */
    private static final Pattern ACTION_FORMAT = Pattern.compile("^[A-Z][A-Z0-9]*(_[A-Z0-9]+)*$");

    /** Roles of the API Gateway contract v3, persons and services. */
    private static final Set<String> GATEWAY_ROLES = Set.of("ADMIN", "GESTOR", "PROFESSOR", "STUDENT", "MS");

    /** Key fragments whose values never reach the shared audit stream. */
    private static final List<String> SENSITIVE_KEY_FRAGMENTS =
            List.of("apikey", "token", "password", "secret", "authorization", "privatekey");

    /** Logger of masked keys; it logs key names, never values. */
    private static final Logger LOG = LoggerFactory.getLogger(AdministrativeAuditPublisherImpl.class);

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
     * Requires the caller's read-write transaction, like DomainEventOutbox.
     *
     * @param event action, target, targetKey, actorId and actorRole required
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(AdministrativeAuditEventDto event) {
        validate(event);
        // MANDATORY also joins a read-only transaction, whose flush mode is
        // MANUAL: the outbox INSERT would be dropped without any error.
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("The audit event cannot be written inside a read-only transaction");
        }
        AdministrativeAuditEventDto payload = AdministrativeAuditEventDto.builder()
                .action(event.getAction())
                .target(event.getTarget())
                .targetKey(event.getTargetKey())
                .oldValue(event.getOldValue() == null ? null : sanitizeMap(event.getOldValue(), "oldValue"))
                .newValue(event.getNewValue() == null ? null : sanitizeMap(event.getNewValue(), "newValue"))
                .actorId(event.getActorId())
                .actorRole(event.getActorRole())
                .build();
        // The actor is the partition key, as in the PARAMETER_CHANGED audit
        // event: the actions of one actor keep their order in the stream.
        domainEventOutbox.append(OutboxEventRequestDto.builder()
                .aggregateType(payload.getTarget())
                .aggregateId(payload.getTargetKey())
                .partitionKey(payload.getActorId())
                .eventType(payload.getAction())
                .payload(payload)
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
        requireText(event.getActorRole(), "actorRole");
        if (!ACTION_FORMAT.matcher(event.getAction()).matches()) {
            throw new IllegalArgumentException("The audit action must be in SCREAMING_SNAKE_CASE");
        }
        if (!GATEWAY_ROLES.contains(event.getActorRole())) {
            throw new IllegalArgumentException(
                    "The audit actorRole must be one of ADMIN, GESTOR, PROFESSOR, STUDENT or MS");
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

    /**
     * Copies a snapshot, masking sensitive keys at any depth.
     *
     * @param snapshot map received from the caller, never modified
     * @param path location of the map, used in messages
     * @return the masked copy
     */
    private Map<String, Object> sanitizeMap(Map<?, ?> snapshot, String path) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : snapshot.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String keyPath = path + "." + key;
            if (isSensitive(key)) {
                LOG.warn("Masked the sensitive key {} of an audit event", keyPath);
                copy.put(key, MASK);
            } else {
                copy.put(key, sanitizeValue(entry.getValue(), keyPath));
            }
        }
        return copy;
    }

    /**
     * Accepts plain values, maps and collections; rejects anything else.
     *
     * @param value value of a snapshot entry
     * @param path location of the value, used in messages
     * @return the value, or a masked copy of a nested map or collection
     */
    private Object sanitizeValue(Object value, String path) {
        if (value == null || isPlainValue(value)) {
            return value;
        }
        if (value instanceof Map<?, ?> nested) {
            return sanitizeMap(nested, path);
        }
        if (value instanceof Collection<?> items) {
            List<Object> copy = new ArrayList<>();
            for (Object item : items) {
                copy.add(sanitizeValue(item, path));
            }
            return copy;
        }
        // An entity or a DTO may carry secrets or lazy proxies that break the
        // JSON serialization, and with it the caller's whole transaction.
        throw new IllegalArgumentException(
                "The audit event " + path + " must hold plain values, maps or lists");
    }

    /**
     * Tells whether a value serializes as a plain JSON scalar.
     *
     * @param value non-null value of a snapshot entry
     * @return true for text, numbers, booleans, enums, UUIDs and dates
     */
    private boolean isPlainValue(Object value) {
        return value instanceof CharSequence || value instanceof Number || value instanceof Boolean
                || value instanceof Enum<?> || value instanceof UUID || value instanceof TemporalAccessor;
    }

    /**
     * Tells whether a key names a secret, ignoring case and separators.
     *
     * @param key key of a snapshot entry
     * @return true when its value must be masked
     */
    private boolean isSensitive(String key) {
        String normalized = key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        return SENSITIVE_KEY_FRAGMENTS.stream().anyMatch(normalized::contains);
    }
}
