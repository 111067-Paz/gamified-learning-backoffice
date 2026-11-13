package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.AuditEntry;
import ar.edu.utn.frc.tup.p4.administration.repositories.AuditEntryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorContext;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditCorrelationResolver;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecorder;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditSnapshotSanitizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.regex.Pattern;

/** Persists an audit entry atomically with its caller's business mutation. */
@Service
@RequiredArgsConstructor
public class AuditRecorderImpl implements AuditRecorder {

    /** Stable default source used by local administrative actions. */
    private static final String DEFAULT_SOURCE = "backoffice-service";

    /** Historical display name column limit. */
    private static final int DISPLAY_NAME_LENGTH = 200;

    /** Uppercase words and digits separated by single underscores. */
    private static final Pattern TYPE_FORMAT = Pattern.compile("^[A-Z][A-Z0-9]*(_[A-Z0-9]+)*$");

    /** Local persistence, never a remote boundary. */
    private final AuditEntryRepository repository;

    /** Shared masking and plain-value policy. */
    private final AuditSnapshotSanitizer sanitizer;

    /** Trusted Gateway correlation context. */
    private final AuditCorrelationResolver correlationResolver;

    /** Pre-resolved identity; never performs directory work in a transaction. */
    private final AuditActorContext actorContext;

    /** Joins but never creates a transaction; the guard owns failure semantics.
     * @param record audit write contract
     */
    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public void record(AuditRecord record) {
        requireWritableTransaction();
        validate(record);
        AuditEntry entry = new AuditEntry();
        entry.setOrganizationId(record.getOrganizationId());
        entry.setOccurredAt(record.getOccurredAt() == null ? Instant.now() : record.getOccurredAt());
        entry.setEventType(record.getEventType());
        entry.setEntityType(record.getEntityType());
        entry.setEntityKey(record.getEntityKey());
        entry.setEntityLabel(truncate(StringUtils.hasText(record.getEntityLabel())
                ? record.getEntityLabel() : record.getEntityKey()));
        entry.setActorId(record.getActorId());
        entry.setActorName(truncate(resolveActorName(record)));
        entry.setActorRole(record.getActorRole());
        entry.setActorKind(record.getActorKind().name());
        entry.setOldValue(sanitizer.sanitize(record.getOldValue(), "oldValue"));
        entry.setNewValue(sanitizer.sanitize(record.getNewValue(), "newValue"));
        entry.setReason(record.getReason());
        entry.setCourseId(record.getCourseId());
        entry.setCorrelationId(record.getCorrelationId() == null ? correlationResolver.current() : record.getCorrelationId());
        entry.setSource(StringUtils.hasText(record.getSource()) ? record.getSource() : DEFAULT_SOURCE);
        entry.setSourceEventId(record.getSourceEventId());
        repository.save(entry);
    }

    /** Applies explicit-name precedence and prevents cross-actor attribution.
     * @param record audit write contract
     * @return explicit or matching request name, otherwise null
     */
    private String resolveActorName(AuditRecord record) {
        if (record.getActorName() != null) {
            return record.getActorName();
        }
        return record.getActorId() != null && record.getActorId().equals(actorContext.getActorId())
                ? actorContext.getActorName() : null;
    }

    /** Rejects missing transactions before the repository can open its own. */
    private void requireWritableTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("The audit entry requires an active transaction");
        }
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("The audit entry cannot be written inside a read-only transaction");
        }
    }

    /** Validates required routing and identity fields.
     * @param record audit write contract
     */
    private void validate(AuditRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("The audit record must not be null");
        }
        if (record.getOrganizationId() == null) {
            throw new IllegalArgumentException("The audit record organizationId must not be null");
        }
        requireType(record.getEventType(), "eventType");
        requireType(record.getEntityType(), "entityType");
        if (!StringUtils.hasText(record.getEntityKey())) {
            throw new IllegalArgumentException("The audit record entityKey must not be blank");
        }
        if (record.getActorKind() == null) {
            throw new IllegalArgumentException("The audit record actorKind must not be null");
        }
    }

    /** Validates one SCREAMING_SNAKE_CASE type name.
     * @param value type name
     * @param field field name for diagnostics
     */
    private void requireType(String value, String field) {
        if (!StringUtils.hasText(value) || !TYPE_FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("The audit record " + field + " must be in SCREAMING_SNAKE_CASE");
        }
    }

    /** Limits historical display names to their storage width.
     * @param value nullable display name
     * @return original text or its first 200 characters
     */
    private String truncate(String value) {
        return value == null || value.length() <= DISPLAY_NAME_LENGTH ? value : value.substring(0, DISPLAY_NAME_LENGTH);
    }
}
