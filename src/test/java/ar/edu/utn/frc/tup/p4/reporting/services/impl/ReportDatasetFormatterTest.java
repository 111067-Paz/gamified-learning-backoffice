package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for ReportDatasetFormatter")
class ReportDatasetFormatterTest {

    @Mock
    private CohortSummaryQuery cohortSummaryQuery;

    @InjectMocks
    private ReportDatasetFormatter formatter;

    @Test
    @DisplayName("getHeaders for COHORT_SUMMARY returns the student columns")
    void getHeaders_cohortSummary_returnsStudentColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(ExportType.COHORT_SUMMARY);

        // THEN
        assertEquals(List.of("studentId", "courseId", "attempts", "passed", "failed",
                "challengesPassed", "challengesFailed", "livesExhausted", "riskLevel", "lastActivityAt"), headers);
    }

    @Test
    @DisplayName("getHeaders for TEACHER_PANEL returns the student columns")
    void getHeaders_teacherPanel_returnsStudentColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(ExportType.TEACHER_PANEL);

        // THEN
        assertEquals(List.of("studentId", "courseId", "attempts", "passed", "failed",
                "challengesPassed", "challengesFailed", "livesExhausted", "riskLevel", "lastActivityAt"), headers);
    }

    @Test
    @DisplayName("getHeaders for DYNAMIC_METRICS returns the metric columns")
    void getHeaders_dynamicMetrics_returnsMetricColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(ExportType.DYNAMIC_METRICS);

        // THEN
        assertEquals(List.of("metric", "courseId", "value", "generatedAt"), headers);
    }

    @Test
    @DisplayName("getRows for a cohort report without course returns no rows")
    void getRows_cohortSummaryWithoutCourse_returnsEmpty() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, null, "20261008_120000");

        // THEN
        assertEquals(List.of(), rows);
    }

    @Test
    @DisplayName("getRows for a cohort report when the query answers null returns no rows")
    void getRows_cohortSummaryWithNullSummaries_returnsEmpty() {
        // GIVEN
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(null);

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", "20261008_120000");

        // THEN
        assertEquals(List.of(), rows);
    }

    @Test
    @DisplayName("getRows for a cohort report maps every column and defaults the null fields")
    void getRows_cohortSummaryWithStudents_mapsEveryColumn() {
        // GIVEN
        OffsetDateTime lastActivityAt = OffsetDateTime.of(2026, 10, 8, 12, 0, 0, 0, ZoneOffset.UTC);
        StudentActivitySummaryDto full = StudentActivitySummaryDto.builder()
                .studentId("std-1")
                .courseId("C-1")
                .attempts(10)
                .passed(7)
                .failed(3)
                .challengesPassed(4)
                .challengesFailed(1)
                .livesExhausted(1)
                .riskLevel(RiskLevel.GREEN)
                .lastActivityAt(lastActivityAt)
                .build();
        StudentActivitySummaryDto empty = new StudentActivitySummaryDto();
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(List.of(full, empty));

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.TEACHER_PANEL, "C-1", "20261008_120000");

        // THEN
        assertEquals(2, rows.size());
        assertEquals(List.of("std-1", "C-1", "10", "7", "3", "4", "1", "1", "GREEN",
                        lastActivityAt.toString()),
                rows.get(0));
        assertEquals(List.of("", "", "0", "0", "0", "0", "0", "0", "", ""), rows.get(1));
    }

    @Test
    @DisplayName("getRows for a dynamic report without course targets the ALL course")
    void getRows_dynamicMetricsWithoutCourse_targetsAll() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.DYNAMIC_METRICS, null, "20261008_120000");

        // THEN
        assertEquals(List.of(List.of("DYNAMIC_METRICS_SUMMARY", "ALL", "SUCCESS", "20261008_120000")), rows);
    }

    @Test
    @DisplayName("getRows for a dynamic report with course targets that course")
    void getRows_dynamicMetricsWithCourse_targetsThatCourse() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.DYNAMIC_METRICS, "C-1", "20261008_120000");

        // THEN
        assertEquals(List.of(List.of("DYNAMIC_METRICS_SUMMARY", "C-1", "SUCCESS", "20261008_120000")), rows);
    }

    @Test
    @DisplayName("getHeaders with a null export type falls back to the metric columns")
    void getHeaders_nullType_returnsMetricColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(null);

        // THEN
        assertEquals(List.of("metric", "courseId", "value", "generatedAt"), headers);
    }

    @Test
    @DisplayName("getRows for a teacher panel without course returns no rows")
    void getRows_teacherPanelWithoutCourse_returnsEmpty() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.TEACHER_PANEL, null, "20261008_120000");

        // THEN
        assertEquals(List.of(), rows);
    }

    @Test
    @DisplayName("getRows for a cohort report with an empty student list returns no rows")
    void getRows_cohortSummaryWithEmptyList_returnsEmpty() {
        // GIVEN
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(List.of());

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", "20261008_120000");

        // THEN
        assertEquals(List.of(), rows);
    }
}
