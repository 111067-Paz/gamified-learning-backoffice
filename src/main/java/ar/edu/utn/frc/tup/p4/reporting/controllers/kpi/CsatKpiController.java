package ar.edu.utn.frc.tup.p4.reporting.controllers.kpi;

import ar.edu.utn.frc.tup.p4.authz.RequirePermission;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.common.dtos.PageDto;
import ar.edu.utn.frc.tup.p4.configs.security.BackofficePermissions;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.kpi.CourseKpiPageRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.kpi.CsatKpiDto;
import ar.edu.utn.frc.tup.p4.reporting.services.CsatKpiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Controller of the CSAT KPIs (HU13). The roles open the door here; which
 * course a PROFESSOR may read is decided by the scope resolver in the service.
 */
@RestController
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports", "/api/reports"})
@RequiredArgsConstructor
@Tag(name = "KPIs", description = "HU13 - CSAT KPIs")
public class CsatKpiController {

    /** Use case of the CSAT KPIs. */
    private final CsatKpiService csatKpiService;

    // Hidden values (insufficient sample, survey still open) are null in the
    // body, abstentions included, never zero.
    /**
     * Returns the CSAT KPIs of a course.
     *
     * @param courseId course identifier
     * @return the KPIs of the course, or why they are hidden
     */
    @Operation(
            summary = "CSAT KPIs of a course",
            description = "Roles: `ADMIN`, `PROFESSOR` (own course only). The values are shown only with at "
                    + "least PAR-18 answers and once the survey closed, for every role. Otherwise only the "
                    + "number of answers is returned and the other values are null, abstentions included.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "KPIs of the course, or why they are hidden",
                    content = @Content(schema = @Schema(implementation = CsatKpiDto.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - invalid course identifier",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - teacher not assigned to the course or insufficient role",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Not Found - the course is outside the active organization",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.PERSONS_ONLY)
    @GetMapping("/courses/{courseId}/kpis")
    @RequirePermission(value = BackofficePermissions.CSAT_READ, legacyRoles = {"ADMIN", "PROFESSOR"})
    public ResponseEntity<CsatKpiDto> getCourseKpis(
            @Parameter(description = "Course identifier", required = true)
            @PathVariable("courseId") final String courseId) {
        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException("Course ID must not be null or blank");
        }
        return ResponseEntity.ok(csatKpiService.getCourseKpis(courseId));
    }

    /**
     * Returns the organization view of the CSAT KPIs from the legacy platform route.
     *
     * @return the consolidated first, then one entry per course sorted by id
     */
    @Operation(
            summary = "Organization CSAT KPIs",
            description = "Role: `ADMIN` with a trusted organization context. This legacy route is scoped "
                    + "to that organization. The first entry is the consolidated, with course id `ALL`; then "
                    + "one entry per course, sorted by course id and never ranked. Each course follows the "
                    + "same visibility rules as the course view, and the consolidated adds only visible courses.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Consolidated KPIs followed by the breakdown by course",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = CsatKpiDto.class)))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - the caller is not an ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Not Found - trusted organization context is missing",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.PERSONS_ONLY)
    @GetMapping("/platform")
    @RequirePermission(value = BackofficePermissions.CSAT_PLATFORM_READ, legacyRoles = {"ADMIN"})
    public ResponseEntity<List<CsatKpiDto>> getPlatformKpis() {
        return ResponseEntity.ok(csatKpiService.getPlatformKpis());
    }

    // POST because the admin screen may send thousands of course identifiers,
    // which do not fit a query string. It reads only: nothing is stored.
    /**
     * Returns one page of the KPIs by course of the platform view.
     *
     * @param request the courses, the status, the order and the page asked for
     * @return the page of courses, with the total of the matching ones
     */
    @Operation(
            summary = "Page of the organization CSAT KPIs by course",
            description = "Role: `ADMIN` with a trusted organization context. The courses of the platform "
                    + "view, without the consolidated, filtered and sorted before they are paged, so the "
                    + "total counts every matching course. The names and dates of the courses live in "
                    + "Courses: the screen sends the identifiers that match its search in `course_ids`, "
                    + "in the order it wants them when it sorts by name. Read only.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "One page of the KPIs by course",
                    content = @Content(schema = @Schema(implementation = PageDto.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - invalid courses, status, sort, page or size",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - the caller is not an ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Not Found - trusted organization context is missing",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.PERSONS_ONLY)
    @PostMapping("/platform/courses/query")
    @RequirePermission(value = BackofficePermissions.CSAT_PLATFORM_READ, legacyRoles = {"ADMIN"})
    public ResponseEntity<PageDto<CsatKpiDto>> getPlatformCoursePage(
            @Valid @RequestBody final CourseKpiPageRequestDto request) {
        return ResponseEntity.ok(csatKpiService.getPlatformCoursePage(request));
    }
}
