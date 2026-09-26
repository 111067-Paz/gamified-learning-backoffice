package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Records the outcome of every event the ingestion consumers handle (S7,
 * HU08): the accepted events and the per-team counters behind the ingestion
 * monitor and the freshness report.
 */
public interface IngestionRecorder {

    /**
     * Records what a consumer did with an event.
     *
     * @param sourceTeam team that published the event, e.g. T02 or T03
     * @param topic Kafka topic the event was read from
     * @param envelope parsed envelope; required for {@link IngestionOutcome#PROCESSED},
     *     may be null for {@link IngestionOutcome#DEAD_LETTERED} when it could not be parsed
     * @param outcome what the consumer did with the event
     */
    void record(String sourceTeam, String topic, EventEnvelope<JsonNode> envelope, IngestionOutcome outcome);
}
