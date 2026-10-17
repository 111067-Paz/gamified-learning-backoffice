package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for ReportDatasetFormatter")
class ReportDatasetFormatterTest {

    /** Readable columns of the cohort summary and the teacher panel exports. */
    private static final List<String> STUDENT_HEADERS = List.of("Alumno", "Curso", "Intentos", "Intentos aprobados",
            "Intentos desaprobados", "Desafíos aprobados", "Desafíos desaprobados", "Vidas agotadas",
            "Nivel de riesgo", "Última actividad");

    /** Readable columns of the dynamic metrics export. */
    private static final List<String> METRIC_HEADERS = List.of("Métrica", "Curso", "Valor", "Generado el");

    /** Instant the exports of these tests are generated at: 09:00 in Cordoba. */
    private static final OffsetDateTime GENERATED_AT = OffsetDateTime.of(2026, 10, 8, 12, 0, 0, 0, ZoneOffset.UTC);

    @Mock
    private CohortSummaryQuery cohortSummaryQuery;

    private ReportEngineProperties engineProperties;

    private ReportDatasetFormatter formatter;

    @BeforeEach
    void setUp() {
        engineProperties = new ReportEngineProperties();
        formatter = new ReportDatasetFormatter(cohortSummaryQuery, engineProperties);
    }

    @Test
    @DisplayName("getHeaders for COHORT_SUMMARY returns the student columns")
    void getHeaders_cohortSummary_returnsStudentColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(ExportType.COHORT_SUMMARY);

        // THEN
        assertEquals(STUDENT_HEADERS, headers);
    }

    @Test
    @DisplayName("getHeaders for TEACHER_PANEL returns the student columns")
    void getHeaders_teacherPanel_returnsStudentColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(ExportType.TEACHER_PANEL);

        // THEN
        assertEquals(STUDENT_HEADERS, headers);
    }

    @Test
    @DisplayName("getHeaders for DYNAMIC_METRICS returns the metric columns")
    void getHeaders_dynamicMetrics_returnsMetricColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(ExportType.DYNAMIC_METRICS);

        // THEN
        assertEquals(METRIC_HEADERS, headers);
    }

    @Test
    @DisplayName("getRows for a cohort report without course returns no rows")
    void getRows_cohortSummaryWithoutCourse_returnsEmpty() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, null, GENERATED_AT);

        // THEN
        assertEquals(List.of(), rows);
    }

    @Test
    @DisplayName("getRows for a cohort report when the query answers null returns no rows")
    void getRows_cohortSummaryWithNullSummaries_returnsEmpty() {
        // GIVEN
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(null);

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", GENERATED_AT);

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
        List<List<String>> rows = formatter.getRows(ExportType.TEACHER_PANEL, "C-1", GENERATED_AT);

        // THEN
        assertEquals(2, rows.size());
        assertEquals(List.of("std-1", "C-1", "10", "7", "3", "4", "1", "1", "Riesgo bajo", "08/10/2026 09:00"),
                rows.get(0));
        assertEquals(List.of("", "", "0", "0", "0", "0", "0", "0", "", ""), rows.get(1));
    }

    @Test
    @DisplayName("getRows for a dynamic report without course targets the ALL course")
    void getRows_dynamicMetricsWithoutCourse_targetsAll() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.DYNAMIC_METRICS, null, GENERATED_AT);

        // THEN
        assertEquals(List.of(List.of("Resumen de métricas dinámicas", "Todos los cursos", "Correcto",
                "08/10/2026 09:00")), rows);
    }

    @Test
    @DisplayName("getRows for a dynamic report with course targets that course")
    void getRows_dynamicMetricsWithCourse_targetsThatCourse() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.DYNAMIC_METRICS, "C-1", GENERATED_AT);

        // THEN
        assertEquals(List.of(List.of("Resumen de métricas dinámicas", "C-1", "Correcto", "08/10/2026 09:00")), rows);
    }

    @Test
    @DisplayName("getHeaders with a null export type falls back to the metric columns")
    void getHeaders_nullType_returnsMetricColumns() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(null);

        // THEN
        assertEquals(METRIC_HEADERS, headers);
    }

    @Test
    @DisplayName("getRows for a teacher panel without course returns no rows")
    void getRows_teacherPanelWithoutCourse_returnsEmpty() {
        // GIVEN / WHEN
        List<List<String>> rows = formatter.getRows(ExportType.TEACHER_PANEL, null, GENERATED_AT);

        // THEN
        assertEquals(List.of(), rows);
    }

    @Test
    @DisplayName("getRows for a cohort report with an empty student list returns no rows")
    void getRows_cohortSummaryWithEmptyList_returnsEmpty() {
        // GIVEN
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(List.of());

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", GENERATED_AT);

        // THEN
        assertEquals(List.of(), rows);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ExportType.class)
    @DisplayName("getHeaders gives distinct readable labels without technical identifiers")
    void getHeaders_everyExportType_areReadableLabels(ExportType type) {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(type);

        // THEN
        assertEquals(headers.size(), Set.copyOf(headers).size(), "the labels must be distinct");
        for (String header : headers) {
            assertFalse(header.isBlank(), "a label must not be blank");
            assertFalse(header.matches(".*[a-z][A-Z].*"), header + " looks like a camelCase identifier");
            assertFalse(header.contains("_"), header + " looks like a snake_case identifier");
            assertFalse(header.matches("(?i).*\\bid\\b.*"), header + " exposes an identifier");
        }
    }

    @Test
    @DisplayName("getRows for a cohort report gives one value for each header")
    void getRows_cohortSummary_hasOneValuePerHeader() {
        // GIVEN
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(List.of(new StudentActivitySummaryDto()));

        // WHEN
        List<String> headers = formatter.getHeaders(ExportType.COHORT_SUMMARY);
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", GENERATED_AT);

        // THEN
        assertEquals(headers.size(), rows.get(0).size());
    }

    @ParameterizedTest(name = "{0} is written as {1}")
    @CsvSource({"RED, Riesgo alto", "YELLOW, Riesgo medio", "GREEN, Riesgo bajo"})
    @DisplayName("getRows writes the risk level in words, as the screen does")
    void getRows_riskLevel_isWrittenInWords(RiskLevel level, String expected) {
        // GIVEN
        StudentActivitySummaryDto summary = StudentActivitySummaryDto.builder().riskLevel(level).build();
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(List.of(summary));

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", GENERATED_AT);

        // THEN
        assertEquals(expected, rows.get(0).get(STUDENT_HEADERS.indexOf("Nivel de riesgo")));
    }

    @Test
    @DisplayName("getRows writes the last activity in the engine zone, not in UTC")
    void getRows_lastActivity_usesEngineZone() {
        // GIVEN: 02:30 UTC of the 9th is 23:30 of the 8th in Cordoba (UTC-3)
        OffsetDateTime lastActivityAt = OffsetDateTime.of(2026, 10, 9, 2, 30, 0, 0, ZoneOffset.UTC);
        StudentActivitySummaryDto summary = StudentActivitySummaryDto.builder().lastActivityAt(lastActivityAt).build();
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(List.of(summary));

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", GENERATED_AT);

        // THEN
        assertEquals("08/10/2026 23:30", rows.get(0).get(STUDENT_HEADERS.indexOf("Última actividad")));
    }

    @Test
    @DisplayName("getRows takes the zone from the engine configuration")
    void getRows_customEngineZone_isHonoured() {
        // GIVEN: the engine works in UTC
        engineProperties.setZoneId(ZoneOffset.UTC);
        OffsetDateTime lastActivityAt = OffsetDateTime.of(2026, 10, 9, 2, 30, 0, 0, ZoneOffset.UTC);
        StudentActivitySummaryDto summary = StudentActivitySummaryDto.builder().lastActivityAt(lastActivityAt).build();
        when(cohortSummaryQuery.getCohortSummary("C-1")).thenReturn(List.of(summary));

        // WHEN
        List<List<String>> rows = formatter.getRows(ExportType.COHORT_SUMMARY, "C-1", GENERATED_AT);

        // THEN
        assertEquals("09/10/2026 02:30", rows.get(0).get(STUDENT_HEADERS.indexOf("Última actividad")));
    }

    @Test
    @DisplayName("getRows for a dynamic report gives one value for each header")
    void getRows_dynamicMetrics_hasOneValuePerHeader() {
        // GIVEN / WHEN
        List<String> headers = formatter.getHeaders(ExportType.DYNAMIC_METRICS);
        List<List<String>> rows = formatter.getRows(ExportType.DYNAMIC_METRICS, "C-1", GENERATED_AT);

        // THEN
        assertEquals(headers.size(), rows.get(0).size());
    }
}
