package ar.edu.utn.frc.tup.p4.reporting.controllers.panel;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.TeacherPanelService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
class TeacherPanelControllerTest {

    private static final String COURSE_ID = "CS-101";

    @Mock
    private TeacherPanelService teacherPanelService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new TeacherPanelController(teacherPanelService))
                .build();
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/courses/{courseId}/teacher returns 200 and matches OpenAPI schema")
    void getTeacherPanel_returns200() throws Exception {
        StudentActivitySummaryDto student = StudentActivitySummaryDto.builder()
                .studentId("std-1")
                .courseId(COURSE_ID)
                .attempts(5)
                .passed(4)
                .failed(1)
                .riskLevel(RiskLevel.GREEN)
                .build();

        TeacherPanelResponseDto responseDto = TeacherPanelResponseDto.builder()
                .courseId(COURSE_ID)
                .students(List.of(student))
                .riskDistribution(Map.of(RiskLevel.GREEN, 1L, RiskLevel.YELLOW, 0L, RiskLevel.RED, 0L))
                .courseApprovalRate(new BigDecimal("80.00"))
                .build();

        when(teacherPanelService.getTeacherPanel(COURSE_ID)).thenReturn(responseDto);

        mockMvc.perform(get("/api/backoffice/reports/courses/{courseId}/teacher", COURSE_ID)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.courseId").value(COURSE_ID))
                .andExpect(jsonPath("$.students[0].studentId").value("std-1"))
                .andExpect(jsonPath("$.students[0].riskLevel").value("GREEN"))
                .andExpect(jsonPath("$.riskDistribution.GREEN").value(1))
                .andExpect(jsonPath("$.courseApprovalRate").value(80.00));

        verify(teacherPanelService).getTeacherPanel(COURSE_ID);
    }
}
