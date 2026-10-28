package ar.edu.utn.frc.tup.p4.reporting.controllers.panel;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.PlatformTeacherPanelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller for the teacher panel of the whole platform (HU12): every course together,
 * for the administrator.
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports", "/api/reports"})
@RequiredArgsConstructor
@Tag(name = "Teacher panel", description = "HU12 - panel of one course, or of the whole platform for ADMIN")
public class PlatformTeacherPanelController {

    /** Service for aggregating the teacher panel of the platform. */
    private final PlatformTeacherPanelService platformTeacherPanelService;

    /**
     * Retrieves the teacher panel of every course of the platform.
     *
     * @return teacher panel of the platform
     */
    @Operation(
            summary = "Teacher panel of the whole platform",
            description = "Role: `ADMIN` only. Every student row keeps its `course_id`, and a student "
                    + "enrolled in two courses has a row in each, so `risk_distribution` counts "
                    + "enrollments. `course_id` and `lives_config` are null: they belong to one cohort. "
                    + "`course_approval_rate` is the approval rate of the platform.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Panel of the platform",
                    content = @Content(schema = @Schema(implementation = TeacherPanelResponseDto.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - the caller is not an ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping("/platform/teacher")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<TeacherPanelResponseDto> getPlatformTeacherPanel() {
        return ResponseEntity.ok(platformTeacherPanelService.getPlatformPanel());
    }
}
