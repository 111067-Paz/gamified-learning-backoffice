package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertEvaluatorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST controller for querying and managing internal reporting alerts (HU14, Task #326, #327).
 * Strictly internal to Backoffice: does not publish events to Kafka (D-08).
 * Access restricted to administrators (ADMIN).
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports/alerts", "/api/reports/alerts"})
@RequiredArgsConstructor
@Tag(name = "Alerts", description = "Consulta y resolución de alertas internas del Backoffice (HU14, solo ADMIN)")
public class AlertController {

    /** Service evaluating indicator metrics and managing alerts. */
    private final AlertEvaluatorService alertEvaluatorService;

    /**
     * Lists internal alerts filtered optionally by status and course identifier.
     *
     * @param status optional status filter (ACTIVE, RESOLVED)
     * @param courseId optional course filter
     * @return list of alerts
     */
    @Operation(summary = "List alerts", description = "Retrieves internal alerts. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "List of internal alerts",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = AlertResponseDto.class)))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping
    @PreAuthorize(SecurityExpressions.ADMIN)
    public List<AlertResponseDto> getAlerts(
            @RequestParam(value = "status", required = false) final AlertStatus status,
            @RequestParam(value = "courseId", required = false) final String courseId) {
        return alertEvaluatorService.getAlerts(status, courseId);
    }

    /**
     * Manually triggers evaluation of all enabled thresholds against reporting data.
     *
     * @return list of generated or updated alerts
     */
    @Operation(summary = "Evaluate all thresholds", description = "Triggers immediate threshold evaluation. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Processed alerts",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = AlertResponseDto.class)))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/evaluate")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public List<AlertResponseDto> evaluateThresholds() {
        return alertEvaluatorService.evaluateAll();
    }

    /**
     * Resolves an active alert manually.
     *
     * @param id alert identifier
     * @return resolved alert response
     */
    @Operation(summary = "Resolve alert", description = "Resolves an active alert manually. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Alert successfully resolved",
                    content = @Content(schema = @Schema(implementation = AlertResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Not Found - alert does not exist",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/{id}/resolve")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public AlertResponseDto resolveAlert(@PathVariable final UUID id) {
        return alertEvaluatorService.resolveAlert(id);
    }
}
