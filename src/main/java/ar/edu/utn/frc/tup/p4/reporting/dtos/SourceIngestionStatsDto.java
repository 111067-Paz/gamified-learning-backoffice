package ar.edu.utn.frc.tup.p4.reporting.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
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
    @JsonProperty("source_team")
    private String sourceTeam;

    /** Instant of the last event received, or null when none arrived yet. */
    @JsonProperty("last_event_at")
    private OffsetDateTime lastEventAt;

    /** Events processed for the first time. */
    @JsonProperty("events_processed")
    private long eventsProcessed;

    /** Duplicated events discarded by eventId. */
    @JsonProperty("duplicates_discarded")
    private long duplicatesDiscarded;

    /** Malformed events forwarded to the Dead Letter Topic. */
    @JsonProperty("dead_lettered")
    private long deadLettered;

    /**
     * True when the last event is older than the freshness threshold (PAR-23).
     */
    private boolean stale;

    /** Minutes elapsed since the last event, or null when none arrived yet. */
    @JsonProperty("minutes_since_last_event")
    private Long minutesSinceLastEvent;

    /** Freshness threshold in minutes (PAR-23, 15 by default). */
    @JsonProperty("threshold_minutes")
    private Integer thresholdMinutes;
}
