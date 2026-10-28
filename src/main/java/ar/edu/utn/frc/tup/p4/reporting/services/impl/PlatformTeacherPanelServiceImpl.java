package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.PlatformTeacherPanelService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

// The controller lets only ADMIN in, but that does not reach PostgreSQL: V20 forces
// RLS on student_activity_summary, so the ALL scope is applied in this same
// transaction before reading, as PlatformOverviewQueryImpl does.
/**
 * Implementation of {@link PlatformTeacherPanelService}: the panel of every course,
 * counted the same way as the panel of one course.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformTeacherPanelServiceImpl implements PlatformTeacherPanelService {

    /** Decides and applies the scope of the caller: the whole platform for ADMIN. */
    private final ReportScopeResolver reportScopeResolver;

    /** Read model query port for student activity summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /**
     * {@inheritDoc}
     */
    @Override
    public TeacherPanelResponseDto getPlatformPanel() {
        reportScopeResolver.resolve(null);
        final List<StudentActivitySummaryDto> students = cohortSummaryQuery.getPlatformSummary();
        final BigDecimal approvalRate = TeacherPanelAggregates.approvalRate(students);

        log.debug("Built teacher panel of the platform: {} enrollments, rate: {}", students.size(), approvalRate);

        return TeacherPanelResponseDto.builder()
                .students(students)
                .riskDistribution(TeacherPanelAggregates.riskDistribution(students))
                .courseApprovalRate(approvalRate)
                .build();
    }
}
