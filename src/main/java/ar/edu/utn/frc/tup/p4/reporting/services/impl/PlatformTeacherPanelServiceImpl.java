package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.PlatformTeacherPanelService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

// Access is decided by the controller (ADMIN only): there is no course to scope,
// so ReportScopeResolver has nothing to resolve here.
/**
 * Implementation of {@link PlatformTeacherPanelService}: the panel of every course,
 * counted the same way as the panel of one course.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformTeacherPanelServiceImpl implements PlatformTeacherPanelService {

    /** Read model query port for student activity summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /**
     * {@inheritDoc}
     */
    @Override
    public TeacherPanelResponseDto getPlatformPanel() {
        final List<StudentActivitySummaryDto> rawStudents = cohortSummaryQuery.getPlatformSummary();
        final List<StudentActivitySummaryDto> students = rawStudents != null ? rawStudents : List.of();
        final BigDecimal approvalRate = TeacherPanelAggregates.approvalRate(students);

        log.debug("Built teacher panel of the platform: {} enrollments, rate: {}", students.size(), approvalRate);

        return TeacherPanelResponseDto.builder()
                .students(students)
                .riskDistribution(TeacherPanelAggregates.riskDistribution(students))
                .courseApprovalRate(approvalRate)
                .build();
    }
}
