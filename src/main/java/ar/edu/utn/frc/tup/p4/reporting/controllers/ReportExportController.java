package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.authz.RequirePermission;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.BackofficePermissions;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportFileNames;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

/**
 * Controller for asynchronous report exports and downloads (HU09).
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports/exports", "/api/reports/exports"})
@RequiredArgsConstructor
@Tag(name = "Report exports", description = "HU09 - Export of reports to CSV and secure download")
public class ReportExportController {

    /** Service handling report exports and secure downloads. */
    private final ReportExportService reportExportService;

    /**
     * Triggers an asynchronous report export job.
     *
     * @param request configuration payload
     * @return created export job metadata with 202 Accepted
     */
    @Operation(
            summary = "Request report export",
            description = "Roles: `ADMIN`, `PROFESSOR`. Initiates async export and emits EXPORT_READY. "
                    + "`AI_CONSUMPTION_METRICS` is rejected with 501 until T07 consumption data is integrated. "
                    + "`PARAMETERS_AUDIT` ignores course_id (platform-wide); its author column shows a neutral "
                    + "label until a user-name adapter is available. It takes the optional `filters` of GET /audit "
                    + "(resource, actor_id, event_type, from, to) and holds the same rows the audit screen shows; "
                    + "`filters` on any other type is rejected with 400.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "202",
                    description = "Export job accepted and queued for processing",
                    content = @Content(schema = @Schema(implementation = ExportJobResponseDto.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - invalid request payload; course_id is mandatory for "
                            + "COHORT_SUMMARY, TEACHER_PANEL and STUDENTS_AT_RISK; filters is only for "
                            + "PARAMETERS_AUDIT and filters.from must not be after filters.to",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - caller lacks access to the requested scope; "
                            + "PARAMETERS_AUDIT is ADMIN-only",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "501",
                    description = "Not Implemented - AI_CONSUMPTION_METRICS export is not available yet; no job is created",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.PERSONS_ONLY)
    @PostMapping
    @RequirePermission(value = BackofficePermissions.REPORTS_WRITE, legacyRoles = {"ADMIN", "PROFESSOR"},
            sensitive = true)
    public ResponseEntity<ExportJobResponseDto> requestExport(
            @Valid @RequestBody final ExportRequestDto request) {
        final ExportJobResponseDto response = reportExportService.requestExport(request);
        final URI location = URI.create("/api/backoffice/reports/exports/" + response.getJobId());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .location(location)
                .body(response);
    }

    /**
     * Gets current status and details of an export job.
     *
     * @param id export job identifier
     * @return export job metadata
     */
    @Operation(
            summary = "Get export job status",
            description = "Roles: `ADMIN`, `PROFESSOR` (requester only). Returns current execution status.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Export job metadata",
                    content = @Content(schema = @Schema(implementation = ExportJobResponseDto.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - caller cannot access this export job",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Not Found - export job does not exist",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.PERSONS_ONLY)
    @GetMapping("/{id}")
    @RequirePermission(value = BackofficePermissions.REPORTS_READ, legacyRoles = {"ADMIN", "GESTOR", "PROFESSOR"})
    public ResponseEntity<ExportJobResponseDto> getExportJob(
            @Parameter(description = "Export job UUID", required = true)
            @PathVariable("id") final UUID id) {
        final ExportJobResponseDto response = reportExportService.getExportJob(id);
        return ResponseEntity.ok(response);
    }

    /**
     * Securely downloads the generated report file.
     *
     * @param id export job identifier
     * @return binary report file stream
     */
    @Operation(
            summary = "Download exported report",
            description = "Roles: `ADMIN`, `PROFESSOR` (requester only). Downloads generated report file (CSV, PDF, or XLSX).")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Exported report file content (CSV, PDF, or XLSX)",
                    content = {
                            @Content(mediaType = "text/csv"),
                            @Content(mediaType = "application/pdf"),
                            @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                    }),
            @ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - export is not ready or failed",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - caller cannot download this export",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Not Found - export job does not exist",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "410",
                    description = "Gone - export download link has expired (24h limit)",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.PERSONS_ONLY)
    @GetMapping("/{id}/download")
    @RequirePermission(value = BackofficePermissions.REPORTS_READ, legacyRoles = {"ADMIN", "GESTOR", "PROFESSOR"},
            sensitive = true)
    public ResponseEntity<byte[]> downloadExport(
            @Parameter(description = "Export job UUID", required = true)
            @PathVariable("id") final UUID id) {
        final ExportDownloadDto download = reportExportService.downloadExport(id);
        final String safeName = ExportFileNames.safeForHeader(download.getFileName());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeName + "\"")
                .header(HttpHeaders.CONTENT_TYPE, download.getContentType())
                .body(download.getContent());
    }
}
