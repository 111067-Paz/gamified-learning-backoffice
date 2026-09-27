package ar.edu.utn.frc.tup.p4.reporting.dtos.contracts;

import ar.edu.utn.frc.tup.p4.reporting.entities.contracts.ContractMechanism;
import ar.edu.utn.frc.tup.p4.reporting.entities.contracts.ContractStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * One card of the read contracts screen (S8, HT01): the registered contract of
 * a source theme joined with its live ingestion stats and freshness.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReadContractResponseDto {

    /** Source theme, e.g. "T03". */
    private String sourceTeam;

    /** Human readable name of the theme. */
    private String sourceName;

    /** Topic the events arrive on, or null while it is not defined. */
    private String topic;

    /** How the theme delivers its data. */
    private ContractMechanism mechanism;

    /** Agreed event types; empty when none is agreed yet. */
    private List<String> eventTypes;

    /** How far the agreement went. */
    private ContractStatus contractStatus;

    /** Version of the agreed contract, or null while nothing is agreed. */
    private String contractVersion;

    /** Freshness badge of the theme. */
    private FreshnessStatus freshness;

    /** Instant of the last event received, or null when none arrived yet. */
    private OffsetDateTime lastEventAt;

    /** Events processed for the first time. */
    private long eventsProcessed;

    /** Duplicated events discarded by eventId. */
    private long duplicatesDiscarded;

    /** Malformed events forwarded to the Dead Letter Topic. */
    private long deadLettered;

    /** Minutes elapsed since the last event, or null when none arrived yet. */
    private Long minutesSinceLastEvent;

    /** PAR-23 threshold in minutes, or null without an ingestion row. */
    private Integer thresholdMinutes;
}
