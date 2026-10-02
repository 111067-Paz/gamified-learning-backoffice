package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.TeacherPanelService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

        reportScopeResolver.ifPresent(resolver -> resolver.resolve(cleanCourseId));

        final List<StudentActivitySummaryDto> students = cohortSummaryQuery.getCohortSummary(cleanCourseId);

        final Map<RiskLevel, Long> riskDistribution = new EnumMap<>(RiskLevel.class);
        for (RiskLevel level : RiskLevel.values()) {
            riskDistribution.put(level, 0L);
        }

        long totalAttempts = 0L;
        long totalPassed = 0L;

        for (StudentActivitySummaryDto student : students) {
            if (student.getRiskLevel() != null) {
                riskDistribution.put(student.getRiskLevel(), riskDistribution.get(student.getRiskLevel()) + 1L);
            }
            if (student.getAttempts() != null) {
                totalAttempts += student.getAttempts();
            }
            if (student.getPassed() != null) {
                totalPassed += student.getPassed();
            }
        }

        BigDecimal approvalRate = null;
        if (totalAttempts > 0) {
            approvalRate = BigDecimal.valueOf(totalPassed)
                    .multiply(HUNDRED)
                    .divide(BigDecimal.valueOf(totalAttempts), SCALE, RoundingMode.HALF_UP);
        }

        log.debug("Built teacher panel for course {}: {} students, rate: {}",
                cleanCourseId, students.size(), approvalRate);

        return TeacherPanelResponseDto.builder()
                .courseId(cleanCourseId)
                .students(students)
                .riskDistribution(riskDistribution)
                .courseApprovalRate(approvalRate)
                .build();
    }
}
