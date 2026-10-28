package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.CohortRosterDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.TeacherPanelService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.courseconfig.CohortLivesConfigPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Implementation of {@link TeacherPanelService} for HU12.
 * Aggregates student summaries, computes risk distribution and calculates
 * course-specific approval rates.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class TeacherPanelServiceImpl implements TeacherPanelService {

    /** One hundred multiplier for percentage calculations. */
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Scale for rounding approval rate percentages. */
    private static final int SCALE = 2;

    /** Read model query port for cohort student activity summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /** Optional access scope resolver (integrated when #311 is present). */
    private final Optional<ReportScopeResolver> reportScopeResolver;

    /** Effective PAR-12 of the cohort; it runs outside this transaction. */
    private final CohortLivesConfigPort cohortLivesConfigPort;

    /**
     * Retrieves the teacher panel for a course, aggregating student risk and metrics.
     *
     * @param courseId identifier of the course
     * @return teacher panel response containing students and course aggregates
     */
    @Override
    public TeacherPanelResponseDto getTeacherPanel(final String courseId) {
        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException("Course ID must not be null or blank");
        }
        final String cleanCourseId = courseId.trim();

        validateAccess(cleanCourseId);
        validateCourseExists(cleanCourseId);

        final List<StudentActivitySummaryDto> rawStudents = cohortSummaryQuery.getCohortSummary(cleanCourseId);
        final List<StudentActivitySummaryDto> safeStudents = rawStudents != null ? rawStudents : List.of();

        final Map<RiskLevel, Long> riskDistribution = calculateRiskDistribution(safeStudents);
        final BigDecimal approvalRate = calculateApprovalRate(safeStudents);

        log.debug("Built teacher panel for course {}: {} students, rate: {}",
                cleanCourseId, safeStudents.size(), approvalRate);

        return TeacherPanelResponseDto.builder()
                .courseId(cleanCourseId)
                .students(safeStudents)
                .riskDistribution(riskDistribution)
                .courseApprovalRate(approvalRate)
                .livesConfig(cohortLivesConfigPort.resolve(cleanCourseId))
                .build();
    }

    private void validateAccess(final String courseId) {
        if (reportScopeResolver.isEmpty()) {
            final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            final boolean isAdmin = auth != null && auth.getAuthorities() != null && auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ADMIN".equals(a.getAuthority()));
            if (!isAdmin) {
                throw new AccessDeniedException("Teacher scope resolver is not configured; access denied");
            }
        } else {
            reportScopeResolver.get().resolve(courseId);
        }
    }

    // With the resolver, the course is known to exist: it already checked that the
    // cohort is registered for the caller's organization. A cohort without active
    // students is then an empty panel, not a missing course.
    private void validateCourseExists(final String courseId) {
        if (reportScopeResolver.isPresent()) {
            return;
        }
        final List<CohortRosterDto> roster = cohortSummaryQuery.getCohortRoster(courseId);
        if (roster == null || roster.isEmpty()) {
            throw new ResourceNotFoundException(BackofficeErrorCode.BACKOFFICE_COURSE_NOT_FOUND,
                    Map.of("courseId", courseId), "Course not found: " + courseId);
        }
    }

    private Map<RiskLevel, Long> calculateRiskDistribution(final List<StudentActivitySummaryDto> students) {
        final Map<RiskLevel, Long> riskDistribution = new EnumMap<>(RiskLevel.class);
        for (RiskLevel level : RiskLevel.values()) {
            riskDistribution.put(level, 0L);
        }
        for (StudentActivitySummaryDto student : students) {
            if (student.getRiskLevel() != null) {
                riskDistribution.put(student.getRiskLevel(), riskDistribution.get(student.getRiskLevel()) + 1L);
            }
        }
        return riskDistribution;
    }

    // Over the settled challenges of the cohort (US-11): passed ones out of
    // passed plus failed with no attempts left; open challenges do not count.
    private BigDecimal calculateApprovalRate(final List<StudentActivitySummaryDto> students) {
        long totalSettled = 0L;
        long totalPassed = 0L;
        for (StudentActivitySummaryDto student : students) {
            if (student.getChallengesPassed() != null) {
                totalPassed += student.getChallengesPassed();
                totalSettled += student.getChallengesPassed();
            }
            if (student.getChallengesFailed() != null) {
                totalSettled += student.getChallengesFailed();
            }
        }
        if (totalSettled > 0) {
            return BigDecimal.valueOf(totalPassed)
                    .multiply(HUNDRED)
                    .divide(BigDecimal.valueOf(totalSettled), SCALE, RoundingMode.HALF_UP);
        }
        return null;
    }
}
