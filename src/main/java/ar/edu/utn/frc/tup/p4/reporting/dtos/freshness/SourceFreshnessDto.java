package ar.edu.utn.frc.tup.p4.reporting.dtos.freshness;

import ar.edu.utn.frc.tup.p4.reporting.dtos.contracts.FreshnessStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/** Freshness of one source theme a report reads from (HU10). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SourceFreshnessDto {

    /** Source theme, e.g. "T03". */
    private String sourceTeam;

    /** FRESH, STALE, or NO_EVENTS when the theme never published. */
    private FreshnessStatus status;

    /** Instant of the last event received, or null when none arrived yet. */
    private OffsetDateTime lastEventAt;

    /** Minutes elapsed since the last event, or null when none arrived yet. */
    private Long minutesSinceLastEvent;
}
