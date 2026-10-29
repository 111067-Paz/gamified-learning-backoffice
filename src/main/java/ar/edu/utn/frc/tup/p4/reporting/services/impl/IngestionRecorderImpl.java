package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestionCounterRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionOutcome;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionRecorder;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * JPA-backed {@link IngestionRecorder} (S7, HU08): stores accepted events in
 * {@code reporting.ingested_event} and keeps the per-team counters in
 * {@code reporting.ingestion_counter}.
 */
@Service
@RequiredArgsConstructor
public class IngestionRecorderImpl implements IngestionRecorder {

    /** Stored when a legacy envelope carries no producer. */
    static final String UNKNOWN_PRODUCER = "unknown";

    /** Append-only store of the accepted events. */
    private final IngestedEventRepository ingestedEventRepository;

    /** Per-team running totals. */
    private final IngestionCounterRepository ingestionCounterRepository;

    /**
     * Stores the event when processed and adds one to the outcome's counter.
     *
     * @param sourceTeam team that published the event
     * @param topic Kafka topic the event was read from
     * @param envelope parsed envelope, null when it could not be parsed
     * @param outcome what the consumer did with the event
     */
    @Override
    @Transactional
    public void record(String sourceTeam, String topic, EventEnvelope<JsonNode> envelope,
                       IngestionOutcome outcome) {
        ensureCounter(sourceTeam);
        switch (outcome) {
            case PROCESSED -> recordProcessed(sourceTeam, topic, envelope);
            case DUPLICATE -> ingestionCounterRepository.incrementDuplicates(sourceTeam);
            case DEAD_LETTERED -> ingestionCounterRepository.incrementDeadLettered(sourceTeam);
            default -> throw new IllegalArgumentException("Unsupported ingestion outcome: " + outcome);
        }
    }

    /**
     * Creates the empty counter the first time a team shows up.
     *
     * @param sourceTeam team that published the event
     */
    private void ensureCounter(String sourceTeam) {
        if (!ingestionCounterRepository.existsById(sourceTeam)) {
            ingestionCounterRepository.saveAndFlush(IngestionCounter.emptyFor(sourceTeam));
        }
    }

    private void recordProcessed(String sourceTeam, String topic, EventEnvelope<JsonNode> envelope) {
        if (envelope == null) {
            throw new IllegalArgumentException("A processed event needs its envelope");
        }
        OffsetDateTime receivedAt = OffsetDateTime.now(ZoneOffset.UTC);

        IngestedEvent ingestedEvent = new IngestedEvent();
        ingestedEvent.setEventId(envelope.eventId().toString());
        ingestedEvent.setOrganizationId(envelope.organizationId());
        ingestedEvent.setSourceTeam(sourceTeam);
        ingestedEvent.setTopic(topic);
        ingestedEvent.setEventType(envelope.eventType());
        ingestedEvent.setProducer(envelope.producer() == null ? UNKNOWN_PRODUCER : envelope.producer());
        ingestedEvent.setOccurredAt(occurredAt(envelope, receivedAt));
        ingestedEvent.setReceivedAt(receivedAt);
        ingestedEvent.setPayload(envelope.payload() == null ? null : envelope.payload().toString());
        ingestedEventRepository.save(ingestedEvent);

        ingestionCounterRepository.incrementProcessed(sourceTeam, receivedAt);
    }

    // An invalid timestamp never gets here: the envelope parse fails and the
    // record goes to the DLT. A missing one only leaves the origin time unknown,
    // so the reception instant stands in for it.
    /**
     * Envelope timestamp in UTC, or the reception instant when it is missing.
     *
     * @param envelope parsed envelope
     * @param receivedAt instant the event was accepted
     * @return the instant the event occurred at
     */
    private static OffsetDateTime occurredAt(EventEnvelope<JsonNode> envelope, OffsetDateTime receivedAt) {
        return envelope.timestamp() == null
                ? receivedAt
                : OffsetDateTime.ofInstant(envelope.timestamp(), ZoneOffset.UTC);
    }
}
