package ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Ingestion counters and freshness of one source team (S7, HU08/HU10).
 * Freshness is computed at read time against PAR-23; it is never stored.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Contadores de ingesta y frescura de un tema. La frescura se calcula al leer contra PAR-23.")
public class SourceIngestionStatsDto {

    /** Team that publishes the events, e.g. T02 or T03. */
    @Schema(description = "Tema que publica los eventos", example = "T03")
    private String sourceTeam;

    /** Instant of the last accepted event; null while the team never published. */
    @Schema(description = "Instante del ultimo evento aceptado; null si el tema nunca publico",
            example = "2026-09-26T12:00:00Z")
    private OffsetDateTime lastEventAt;

    /** Events accepted and recorded. */
    @Schema(description = "Eventos aceptados", example = "120")
    private long eventsProcessed;

    /** Redeliveries discarded by the eventId deduplication. */
    @Schema(description = "Reenvios descartados por eventId", example = "3")
    private long duplicatesDiscarded;

    /** Malformed events sent to the Dead Letter Topic. */
    @Schema(description = "Eventos mal formados enviados al DLT", example = "1")
    private long deadLettered;

    /** True when the last event is older than the threshold, or the team never published. */
    @Schema(description = "true si el ultimo evento supera el umbral o el tema nunca publico", example = "false")
    private boolean stale;

    /** Whole minutes since the last event; null while the team never published. */
    @Schema(description = "Minutos enteros desde el ultimo evento; null si el tema nunca publico", example = "4")
    private Long minutesSinceLastEvent;

    /** Freshness threshold used, in minutes (PAR-23, 15 when it is not configured). */
    @Schema(description = "Umbral de frescura aplicado en minutos (PAR-23; 15 si no esta configurado)",
            example = "15")
    private int thresholdMinutes;
}
