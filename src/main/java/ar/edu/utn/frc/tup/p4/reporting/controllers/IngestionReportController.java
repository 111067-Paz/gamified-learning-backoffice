package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestedEventDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.SourceIngestionStatsDto;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestedEventQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionStatsQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller of the ingestion monitor (S7, HU08/HU10).
 * Thin layer: delegates to the read ports and returns plain JSON arrays.
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports", "/api/reports"})
@RequiredArgsConstructor
@Tag(name = "Ingestion", description = "Monitor de ingesta y frescura por tema")
public class IngestionReportController {

    /** Default size of the latest-events page. */
    private static final String DEFAULT_EVENTS_LIMIT = "50";

    /** Read port for the per-team counters and freshness. */
    private final IngestionStatsQuery ingestionStatsQuery;

    /** Read port for the latest accepted events. */
    private final IngestedEventQuery ingestedEventQuery;

    /**
     * Lists the counters and freshness of every source team.
     * @return one entry per source team, sorted by team
     */
    @Operation(
            summary = "Frescura y contadores por tema",
            description = "Devuelve por tema el ultimo evento, los contadores de procesados, duplicados y DLT, "
                    + "y si esta desactualizado segun PAR-23 (15 minutos si no esta configurado). Suma los "
                    + "eventos aceptados en la ultima hora, el ratio de errores (DLT sobre procesados + DLT, "
                    + "sin duplicados) y el semaforo health_status: STALE si esta desactualizado; si no, "
                    + "DEGRADED con error_ratio mayor a 0.05; si no, HEALTHY. Rol: solo ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Frescura por tema",
                    content = @Content(
                            array = @ArraySchema(schema = @Schema(implementation = SourceIngestionStatsDto.class)))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Rol sin permiso",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/health/freshness")
    public List<SourceIngestionStatsDto> findFreshness() {
        return ingestionStatsQuery.findAllSourceStats();
    }

    /**
     * Lists the latest accepted events, newest first.
     * @param sourceTeam team to filter by; omitted returns every team
     * @param limit maximum number of events, between 1 and 200
     * @return the events
     */
    @Operation(
            summary = "Ultimos eventos ingeridos",
            description = "Devuelve los ultimos eventos aceptados, del mas nuevo al mas viejo, opcionalmente "
                    + "filtrados por tema. Rol: solo ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Ultimos eventos"),
            @ApiResponse(
                    responseCode = "400",
                    description = "limit fuera de rango (1 a 200)",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Rol sin permiso",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/ingestion/events")
    public List<IngestedEventDto> findLatestEvents(
            @Parameter(description = "Tema a filtrar; sin valor devuelve todos", example = "T03")
            @RequestParam(value = "sourceTeam", required = false) String sourceTeam,
            @Parameter(description = "Cantidad maxima de eventos (1 a 200)", example = "50")
            @RequestParam(value = "limit", defaultValue = DEFAULT_EVENTS_LIMIT) int limit) {
        return ingestedEventQuery.findLatestEvents(sourceTeam, limit);
    }
}
