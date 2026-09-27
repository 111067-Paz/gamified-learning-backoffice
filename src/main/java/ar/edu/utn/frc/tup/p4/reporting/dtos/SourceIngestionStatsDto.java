package ar.edu.utn.frc.tup.p4.reporting.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/** Ingestion statistics and data freshness of one source theme (HU08, HU10). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SourceIngestionStatsDto {

    /** Source theme, e.g. "T03". */
    private String sourceTeam;

    /** Instant of the last event received, or null when none arrived yet. */
    private OffsetDateTime lastEventAt;

    /** Events processed for the first time. */
    private long eventsProcessed;

    /** Duplicated events discarded by eventId. */
    private long duplicatesDiscarded;

    /** Malformed events forwarded to the Dead Letter Topic. */
    private long deadLettered;

    /**
     * True when the last event is older than the freshness threshold (PAR-23).
     */
    private boolean stale;

    /** Minutes elapsed since the last event, or null when none arrived yet. */
    private Long minutesSinceLastEvent;

    /** Freshness threshold in minutes (PAR-23, 15 by default). */
    private Integer thresholdMinutes;
}
