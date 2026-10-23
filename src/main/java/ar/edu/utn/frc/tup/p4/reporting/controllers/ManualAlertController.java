package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualAlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Manual alerts (#11865, HU23): a teacher or ADMIN writes a message for the
 * students of one course, and each student gets a notice through the outbox,
 * with the event of "Notificar alumnos" (MANUAL_STUDENT_NOTICE_REQUESTED).
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports/alerts/manual", "/api/reports/alerts/manual"})
@RequiredArgsConstructor
@Tag(name = "Manual alerts", description = "Alerts a teacher or ADMIN sends to students of one course (HU23)")
public class ManualAlertController {

    /** HTTP 400 status code string. */
    private static final String STATUS_BAD_REQUEST = "400";
    /** HTTP 403 status code string. */
    private static final String STATUS_FORBIDDEN = "403";
    /** HTTP 409 status code string: a key reused for another alert. */
    private static final String STATUS_CONFLICT = "409";
    /** Description for HTTP 403 responses. */
    private static final String DESC_FORBIDDEN =
            "Forbidden - caller lacks ADMIN or PROFESSOR role, or does not teach the course";

    /** Service creating and listing manual alerts. */
    private final ManualAlertService manualAlertService;

    /**
     * Creates a manual alert and queues one notice per recipient.
     *
     * @param idempotencyKey client key; the same request again replays it
     * @param request course, title, message and recipients
     * @return 201 with the new alert, or 200 with the stored one on a replay
     */
    @Operation(summary = "Create a manual alert",
            description = "Stores the alert and queues one MANUAL_STUDENT_NOTICE_REQUESTED per student in the "
                    + "outbox, in one transaction. Students receive only the message; the title names the "
                    + "alert in the Backoffice list. Role: ADMIN, or PROFESSOR of the course.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Alert created and notices queued",
                    content = @Content(schema = @Schema(implementation = ManualAlertResponseDto.class))),
            @ApiResponse(responseCode = "200", description = "Replay of an existing Idempotency-Key",
                    content = @Content(schema = @Schema(implementation = ManualAlertResponseDto.class))),
            @ApiResponse(responseCode = STATUS_BAD_REQUEST,
                    description = "Missing Idempotency-Key, invalid body, a student outside the course, "
                            + "or a course with no enrolled students",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = STATUS_FORBIDDEN, description = DESC_FORBIDDEN,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = STATUS_CONFLICT,
                    description = "The caller already used the Idempotency-Key for a different alert "
                            + "(another course, title, message or recipients)",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping
    @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR)
    public ResponseEntity<ManualAlertResponseDto> createManualAlert(
            @RequestHeader("Idempotency-Key") final String idempotencyKey,
            @Valid @RequestBody final ManualAlertRequestDto request) {
        final ManualAlertResponseDto created = manualAlertService.create(request, idempotencyKey);
        return ResponseEntity.status(created.isReplayed() ? HttpStatus.OK : HttpStatus.CREATED).body(created);
    }

    /**
     * Lists manual alerts newest first.
     *
     * @param courseId course to list; omitted, every course (ADMIN only)
     * @return the alerts
     */
    @Operation(summary = "List manual alerts",
            description = "Newest first. A PROFESSOR must name a course they teach. Role: ADMIN or PROFESSOR.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Manual alerts",
                    content = @Content(array = @ArraySchema(
                            schema = @Schema(implementation = ManualAlertResponseDto.class)))),
            @ApiResponse(responseCode = STATUS_FORBIDDEN, description = DESC_FORBIDDEN,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping
    @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR)
    public List<ManualAlertResponseDto> getManualAlerts(
            @RequestParam(value = "courseId", required = false) final String courseId) {
        return manualAlertService.list(courseId);
    }
}
