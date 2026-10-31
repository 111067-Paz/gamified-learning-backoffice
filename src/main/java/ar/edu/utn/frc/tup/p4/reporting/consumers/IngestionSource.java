package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionDisabledReason;

/**
 * A source the reporting ingestion knows, enabled or not (ingestion monitor).
 *
 * @param sourceTeam team that publishes it, e.g. T03
 * @param topic topic it is read from
 * @param consumer logical name of its consumer in the idempotency registry
 * @param disabledReason why it is not ingested; null when it is enabled
 */
public record IngestionSource(String sourceTeam, String topic, String consumer,
        IngestionDisabledReason disabledReason) {

    /**
     * Tells whether the Backoffice ingests the source.
     *
     * @return true when no reason disables it
     */
    public boolean enabled() {
        return disabledReason == null;
    }
}
