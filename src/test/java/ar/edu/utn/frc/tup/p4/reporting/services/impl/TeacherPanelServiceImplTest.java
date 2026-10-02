package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeacherPanelServiceImplTest {

    private static final String COURSE_ID = "CS-101";

    @Mock
    private CohortSummaryQuery cohortSummaryQuery;

    @Mock
    private ReportScopeResolver reportScopeResolver;

    private TeacherPanelServiceImpl teacherPanelService;

    @BeforeEach
    void setUp() {
        teacherPanelService = new TeacherPanelServiceImpl(cohortSummaryQuery, Optional.of(reportScopeResolver));
    }

    @Test
    @DisplayName("getTeacherPanel calculates risk distribution and approval rate correctly")
    void getTeacherPanel_success() {
        StudentActivitySummaryDto student1 = StudentActivitySummaryDto.builder()
                .studentId("std-1")
                .courseId(COURSE_ID)
                .attempts(10)
                .passed(8)
                .failed(2)
                .riskLevel(RiskLevel.GREEN)
                .build();

        StudentActivitySummaryDto student2 = StudentActivitySummaryDto.builder()
                .studentId("std-2")
                .courseId(COURSE_ID)
                .attempts(10)
                .passed(4)
                .failed(6)
                .riskLevel(RiskLevel.YELLOW)
                .build();

        StudentActivitySummaryDto student3 = StudentActivitySummaryDto.builder()
                .studentId("std-3")
                .courseId(COURSE_ID)
                .attempts(10)
                .passed(2)
                .failed(8)
                .riskLevel(RiskLevel.RED)
                .build();

        when(cohortSummaryQuery.getCohortSummary(COURSE_ID))
                .thenReturn(List.of(student1, student2, student3));

        TeacherPanelResponseDto response = teacherPanelService.getTeacherPanel(COURSE_ID);

        assertNotNull(response);
        assertEquals(COURSE_ID, response.getCourseId());
        assertEquals(3, response.getStudents().size());

        verify(reportScopeResolver).resolve(COURSE_ID);

        // Total attempts = 30, passed = 14 -> 14/30 = 46.67%
        assertEquals(new BigDecimal("46.67"), response.getCourseApprovalRate());
        assertEquals(1L, response.getRiskDistribution().get(RiskLevel.GREEN));
        assertEquals(1L, response.getRiskDistribution().get(RiskLevel.YELLOW));
        assertEquals(1L, response.getRiskDistribution().get(RiskLevel.RED));
    }

    @Test
    @DisplayName("getTeacherPanel returns null approval rate when course has zero attempts")
    void getTeacherPanel_zeroAttempts_nullApprovalRate() {
        StudentActivitySummaryDto student1 = StudentActivitySummaryDto.builder()
                .studentId("std-1")
                .courseId(COURSE_ID)
                .attempts(0)
                .passed(0)
                .failed(0)
                .riskLevel(RiskLevel.GREEN)
                .build();

        when(cohortSummaryQuery.getCohortSummary(COURSE_ID))
                .thenReturn(List.of(student1));

        TeacherPanelResponseDto response = teacherPanelService.getTeacherPanel(COURSE_ID);

        assertNotNull(response);
        assertNull(response.getCourseApprovalRate());
        assertEquals(1L, response.getRiskDistribution().get(RiskLevel.GREEN));
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.YELLOW));
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.RED));
    }

    @Test
    @DisplayName("getTeacherPanel handles empty cohort gracefully")
    void getTeacherPanel_emptyCohort() {
        when(cohortSummaryQuery.getCohortSummary(COURSE_ID))
                .thenReturn(List.of());

        TeacherPanelResponseDto response = teacherPanelService.getTeacherPanel(COURSE_ID);

        assertNotNull(response);
        assertEquals(0, response.getStudents().size());
        assertNull(response.getCourseApprovalRate());
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.GREEN));
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.YELLOW));
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.RED));
    }

    @Test
    @DisplayName("getTeacherPanel without ReportScopeResolver bean works normally")
    void getTeacherPanel_noResolver() {
        TeacherPanelServiceImpl serviceWithoutResolver = new TeacherPanelServiceImpl(cohortSummaryQuery, Optional.empty());
        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of());

        TeacherPanelResponseDto response = serviceWithoutResolver.getTeacherPanel(COURSE_ID);
        assertNotNull(response);
    }

    @Test
    @DisplayName("getTeacherPanel throws IllegalArgumentException when courseId is null or blank")
    void getTeacherPanel_invalidCourseId() {
        assertThrows(IllegalArgumentException.class, () -> teacherPanelService.getTeacherPanel(null));
        assertThrows(IllegalArgumentException.class, () -> teacherPanelService.getTeacherPanel("   "));
    }
}
