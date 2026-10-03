package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertThresholdService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST controller for managing configurable alert thresholds (HU14, Task #326).
 * Access is strictly restricted to platform administrators (ADMIN).
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports/alert-thresholds", "/api/reports/alert-thresholds"})
@RequiredArgsConstructor
@Tag(name = "Alert Thresholds", description = "Configuración CRUD de umbrales de alerta (HU14, solo ADMIN)")
public class AlertThresholdController {

    /** Service handling threshold management. */
    private final AlertThresholdService alertThresholdService;

    /**
     * Creates a new configurable alert threshold.
     *
     * @param request threshold payload
     * @return created threshold response
     */
    @Operation(summary = "Create alert threshold", description = "Creates a new alert threshold. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Threshold successfully created",
                    content = @Content(schema = @Schema(implementation = AlertThresholdResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Bad Request - validation failure or invalid range",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<AlertThresholdResponseDto> createThreshold(
            @Valid @RequestBody final AlertThresholdRequestDto request) {
        final AlertThresholdResponseDto response = alertThresholdService.createThreshold(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Lists alert thresholds, optionally filtered by course identifier.
     *
     * @param courseId optional course filter
     * @return list of thresholds
     */
    @Operation(summary = "List alert thresholds", description = "Lists thresholds. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Thresholds list",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = AlertThresholdResponseDto.class)))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping
    @PreAuthorize(SecurityExpressions.ADMIN)
    public List<AlertThresholdResponseDto> getThresholds(
            @RequestParam(value = "courseId", required = false) final String courseId) {
        return alertThresholdService.getThresholds(courseId);
    }

    /**
     * Retrieves an alert threshold by ID.
     *
     * @param id threshold identifier
     * @return threshold response
     */
    @Operation(summary = "Get alert threshold by ID", description = "Retrieves threshold details. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Threshold details",
                    content = @Content(schema = @Schema(implementation = AlertThresholdResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Not Found - threshold does not exist",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping("/{id}")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public AlertThresholdResponseDto getThresholdById(@PathVariable final UUID id) {
        return alertThresholdService.getThresholdById(id);
    }

    /**
     * Updates an existing alert threshold.
     *
     * @param id threshold identifier
     * @param request updated threshold payload
     * @return updated threshold response
     */
    @Operation(summary = "Update alert threshold", description = "Updates an alert threshold. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Threshold successfully updated",
                    content = @Content(schema = @Schema(implementation = AlertThresholdResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Bad Request - invalid range or payload",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = "404", description = "Not Found - threshold does not exist",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PutMapping("/{id}")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public AlertThresholdResponseDto updateThreshold(
            @PathVariable final UUID id,
            @Valid @RequestBody final AlertThresholdRequestDto request) {
        return alertThresholdService.updateThreshold(id, request);
    }

    /**
     * Deletes an alert threshold by ID.
     *
     * @param id threshold identifier
     * @return no content status
     */
    @Operation(summary = "Delete alert threshold", description = "Deletes an alert threshold. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Threshold successfully deleted"),
            @ApiResponse(responseCode = "404", description = "Not Found - threshold does not exist",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - caller lacks ADMIN role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @DeleteMapping("/{id}")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<Void> deleteThreshold(@PathVariable final UUID id) {
        alertThresholdService.deleteThreshold(id);
        return ResponseEntity.noContent().build();
    }
}
