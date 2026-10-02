package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.CohortRosterDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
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

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("getTeacherPanel calculates risk distribution and approval rate correctly")
    void getTeacherPanel_success() {
        CohortRosterDto roster = CohortRosterDto.builder().courseId(COURSE_ID).studentId("std-1").build();
        when(cohortSummaryQuery.getCohortRoster(COURSE_ID)).thenReturn(List.of(roster));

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
        CohortRosterDto roster = CohortRosterDto.builder().courseId(COURSE_ID).studentId("std-1").build();
        when(cohortSummaryQuery.getCohortRoster(COURSE_ID)).thenReturn(List.of(roster));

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
        CohortRosterDto roster = CohortRosterDto.builder().courseId(COURSE_ID).studentId("std-1").build();
        when(cohortSummaryQuery.getCohortRoster(COURSE_ID)).thenReturn(List.of(roster));
        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of());

        TeacherPanelResponseDto response = teacherPanelService.getTeacherPanel(COURSE_ID);

        assertNotNull(response);
        assertEquals(0, response.getStudents().size());
        assertNull(response.getCourseApprovalRate());
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.GREEN));
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.YELLOW));
        assertEquals(0L, response.getRiskDistribution().get(RiskLevel.RED));
    }

    @Test
    @DisplayName("getTeacherPanel throws 404 NOT_FOUND when cohort roster is empty")
    void getTeacherPanel_courseNotFound_throwsNotFound() {
        when(cohortSummaryQuery.getCohortRoster(COURSE_ID)).thenReturn(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> teacherPanelService.getTeacherPanel(COURSE_ID));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    @DisplayName("getTeacherPanel without resolver throws 403 AccessDenied for non-admin user")
    void getTeacherPanel_noResolver_nonAdmin_throwsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("prof-1", null,
                        List.of(new SimpleGrantedAuthority("ROLE_PROFESSOR"))));

        TeacherPanelServiceImpl serviceWithoutResolver =
                new TeacherPanelServiceImpl(cohortSummaryQuery, Optional.empty());

        assertThrows(AccessDeniedException.class,
                () -> serviceWithoutResolver.getTeacherPanel(COURSE_ID));
    }

    @Test
    @DisplayName("getTeacherPanel without resolver allows access for ROLE_ADMIN")
    void getTeacherPanel_noResolver_admin_allowed() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin-1", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        TeacherPanelServiceImpl serviceWithoutResolver =
                new TeacherPanelServiceImpl(cohortSummaryQuery, Optional.empty());

        CohortRosterDto roster = CohortRosterDto.builder().courseId(COURSE_ID).studentId("std-1").build();
        when(cohortSummaryQuery.getCohortRoster(COURSE_ID)).thenReturn(List.of(roster));
        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of());

        TeacherPanelResponseDto response = serviceWithoutResolver.getTeacherPanel(COURSE_ID);
        assertNotNull(response);
        assertEquals(COURSE_ID, response.getCourseId());
    }

    @Test
    @DisplayName("getTeacherPanel handles null summary list defensively without NPE")
    void getTeacherPanel_nullCohortSummary_handlesDefensively() {
        CohortRosterDto roster = CohortRosterDto.builder().courseId(COURSE_ID).studentId("std-1").build();
        when(cohortSummaryQuery.getCohortRoster(COURSE_ID)).thenReturn(List.of(roster));
        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(null);

        TeacherPanelResponseDto response = teacherPanelService.getTeacherPanel(COURSE_ID);

        assertNotNull(response);
        assertEquals(0, response.getStudents().size());
        assertNull(response.getCourseApprovalRate());
    }

    @Test
    @DisplayName("getTeacherPanel throws IllegalArgumentException when courseId is null or blank")
    void getTeacherPanel_invalidCourseId() {
        assertThrows(IllegalArgumentException.class, () -> teacherPanelService.getTeacherPanel(null));
        assertThrows(IllegalArgumentException.class, () -> teacherPanelService.getTeacherPanel("   "));
    }
}
