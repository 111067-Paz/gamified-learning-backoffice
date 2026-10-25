package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertNotificationRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertPageDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertQueryDto;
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
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller querying and managing internal reporting alerts (HU14).
 * Strictly internal to Backoffice: does not publish events to Kafka (D-08).
 * Access restricted to platform administrators (ADMIN).
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports/alerts", "/api/reports/alerts"})
@RequiredArgsConstructor
@Tag(name = "Alerts", description = "Query and manual resolution of Backoffice internal alerts (HU14, ADMIN only)")
public class AlertController {

    /** HTTP 200 status code string. */
    private static final String STATUS_OK = "200";
    /** HTTP 403 status code string. */
    private static final String STATUS_FORBIDDEN = "403";
    /** HTTP 404 status code string. */
    private static final String STATUS_NOT_FOUND = "404";
    /** Description for HTTP 403 response. */
    private static final String DESC_FORBIDDEN = "Forbidden - caller lacks ADMIN role";
    /** Description for HTTP 404 response. */
    private static final String DESC_NOT_FOUND = "Not Found - alert does not exist";

    /** Service evaluating indicator metrics and managing alerts. */
    private final AlertEvaluatorService alertEvaluatorService;

    /**
     * Lists internal alerts filtered optionally by status and course identifier.
     *
     * @param status optional status filter (ACTIVE, RESOLVED)
     * @param courseId optional course filter
     * @return list of alerts
     */
    @Operation(summary = "List alerts",
            description = "Retrieves internal alerts. Role: ADMIN or PROFESSOR.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = STATUS_OK, description = "List of internal alerts",
                    content = @Content(array = @ArraySchema(
                            schema = @Schema(implementation = AlertResponseDto.class)))),
            @ApiResponse(responseCode = STATUS_FORBIDDEN,
                    description = "Forbidden - caller lacks ADMIN or PROFESSOR role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping
    @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR)
    public List<AlertResponseDto> getAlerts(
            @RequestParam(value = "status", required = false) final AlertStatus status,
            @RequestParam(value = "courseId", required = false) final String courseId) {
        return alertEvaluatorService.getAlerts(status, courseId);
    }

    /**
     * Retrieves paginated alerts.
     *
     * @param query pagination and filter parameters
     * @return page of alerts
     */
    @Operation(summary = "List paginated alerts",
            description = "Retrieves paginated internal alerts. Role: ADMIN or PROFESSOR.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = STATUS_OK, description = "Page of internal alerts",
                    content = @Content(schema = @Schema(implementation = AlertPageDto.class))),
            @ApiResponse(responseCode = STATUS_FORBIDDEN,
                    description = "Forbidden - caller lacks ADMIN or PROFESSOR role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping("/page")
    @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR)
    public AlertPageDto getAlertsPage(@Valid @ParameterObject final AlertQueryDto query) {
        final AlertQueryDto safeQuery = query != null ? query : new AlertQueryDto();
        final int page = safeQuery.getPage() != null ? Math.max(0, safeQuery.getPage()) : 0;
        final int rawSize = safeQuery.getSize() != null ? safeQuery.getSize() : AlertQueryDto.DEFAULT_SIZE;
        final int size = Math.clamp(rawSize, AlertQueryDto.MIN_SIZE, AlertQueryDto.MAX_SIZE);
        final Pageable pageable = PageRequest.of(page, size);
        return alertEvaluatorService.getAlerts(safeQuery.getStatus(), safeQuery.getCourseId(), pageable);
    }

    /**
     * Manually triggers evaluation of all enabled thresholds against read models.
     *
     * @return list of generated or updated alerts
     */
    @Operation(summary = "Evaluate all thresholds",
            description = "Triggers immediate threshold evaluation. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = STATUS_OK, description = "Processed alerts",
                    content = @Content(array = @ArraySchema(
                            schema = @Schema(implementation = AlertResponseDto.class)))),
            @ApiResponse(responseCode = STATUS_FORBIDDEN, description = DESC_FORBIDDEN,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/evaluate")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public List<AlertResponseDto> evaluateThresholds() {
        return alertEvaluatorService.evaluateAll();
    }

    /**
     * Resolves an active alert manually. If the indicator remains out of range
     * on subsequent runs, a new alert will be triggered.
     *
     * @param id alert identifier
     * @return resolved alert response
     */
    @Operation(summary = "Resolve alert",
            description = "Resolves an active alert manually. If the indicator remains out of acceptable boundaries "
                    + "during subsequent evaluations, a new alert will be triggered. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = STATUS_OK, description = "Alert successfully resolved",
                    content = @Content(schema = @Schema(implementation = AlertResponseDto.class))),
            @ApiResponse(responseCode = STATUS_NOT_FOUND, description = DESC_NOT_FOUND,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = STATUS_FORBIDDEN, description = DESC_FORBIDDEN,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/{id}/resolve")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public AlertResponseDto resolveAlert(@PathVariable final UUID id) {
        return alertEvaluatorService.resolveAlert(id);
    }

    /**
     * Dispatches pedagogical notices to students affected by an alert (S3-28).
     * @param id alert identifier
     * @param request optional request with student IDs and reason
     * @return updated alert response
     */
    @Operation(summary = "Notify affected students of an alert",
            description = "Dispatches pedagogical notices to students affected by an active alert. "
                    + "Prevents duplicate notifications and records timestamp and actor. "
                    + "Role: ADMIN or PROFESSOR.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = STATUS_OK, description = "Alert successfully notified",
                    content = @Content(schema = @Schema(implementation = AlertResponseDto.class))),
            @ApiResponse(responseCode = "400",
                    description = "Bad Request - invalid request or no affected students found",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = "409",
                    description = "Conflict - alert already notified or no longer active",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = STATUS_NOT_FOUND, description = DESC_NOT_FOUND,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = STATUS_FORBIDDEN,
                    description = "Forbidden - caller lacks ADMIN or PROFESSOR role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/{id}/notify")
    @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR)
    public AlertResponseDto notifyAlert(
            @PathVariable final UUID id,
            @Valid @RequestBody(required = false) final AlertNotificationRequestDto request) {
        return alertEvaluatorService.notifyAlert(id, request);
    }
}
