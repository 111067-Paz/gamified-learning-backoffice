package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Helper component that formats datasets into tabular rows.
 */
@Component
@RequiredArgsConstructor
public class ReportDatasetFormatter {

    /** Readable columns of the cohort summary and teacher panel exports. */
    private static final List<String> STUDENT_HEADERS = List.of("Alumno", "Curso", "Intentos", "Intentos aprobados",
            "Intentos desaprobados", "Desafíos aprobados", "Desafíos desaprobados", "Vidas agotadas",
            "Nivel de riesgo", "Última actividad");

    /** Readable columns of the dynamic metrics export. */
    private static final List<String> METRIC_HEADERS = List.of("Métrica", "Curso", "Valor", "Generado el");

    /** Date and time shape of the exported cells, e.g. 08/10/2026 09:00. */
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Name of the only metric row of the dynamic metrics export. */
    private static final String METRIC_SUMMARY = "Resumen de métricas dinámicas";

    /** Scope shown when the dynamic metrics cover every course. */
    private static final String ALL_COURSES = "Todos los cursos";

    /** Result shown for a metric that was computed. */
    private static final String METRIC_OK = "Correcto";

    /** Query service for cohort and student summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /** Limits, defaults and time zone of the report engine. */
    private final ReportEngineProperties engineProperties;

    /**
     * Resolves CSV headers for the requested export type.
     *
     * @param type export type
     * @return list of column headers
     */
    public List<String> getHeaders(final ExportType type) {
        // passed and failed count attempts; the risk level and the panel rates
        // count settled challenges, so both pairs go out to match the screen.
        if (type == ExportType.COHORT_SUMMARY || type == ExportType.TEACHER_PANEL) {
            return STUDENT_HEADERS;
        }
        return METRIC_HEADERS;
    }

    /**
     * Builds data rows for the export type and scope.
     *
     * @param type export type
     * @param courseId optional course identifier
     * @param generatedAt generation instant
     * @return tabular data rows
     */
    public List<List<String>> getRows(final ExportType type, final String courseId, final OffsetDateTime generatedAt) {
        if (type == ExportType.COHORT_SUMMARY || type == ExportType.TEACHER_PANEL) {
            return buildCohortRows(courseId);
        }
        final String targetCourse = courseId != null ? courseId : ALL_COURSES;
        return List.of(List.of(METRIC_SUMMARY, targetCourse, METRIC_OK, formatDateTime(generatedAt)));
    }

    private List<List<String>> buildCohortRows(final String courseId) {
        final List<List<String>> rows = new ArrayList<>();
        if (courseId == null) {
            return rows;
        }
        final List<StudentActivitySummaryDto> summaries = cohortSummaryQuery.getCohortSummary(courseId);
        if (summaries == null) {
            return rows;
        }
        for (StudentActivitySummaryDto s : summaries) {
            rows.add(buildStudentRow(s));
        }
        return rows;
    }

    private List<String> buildStudentRow(final StudentActivitySummaryDto s) {
        return List.of(
                s.getStudentId() != null ? s.getStudentId() : "",
                s.getCourseId() != null ? s.getCourseId() : "",
                s.getAttempts() != null ? String.valueOf(s.getAttempts()) : "0",
                s.getPassed() != null ? String.valueOf(s.getPassed()) : "0",
                s.getFailed() != null ? String.valueOf(s.getFailed()) : "0",
                s.getChallengesPassed() != null ? String.valueOf(s.getChallengesPassed()) : "0",
                s.getChallengesFailed() != null ? String.valueOf(s.getChallengesFailed()) : "0",
                s.getLivesExhausted() != null ? String.valueOf(s.getLivesExhausted()) : "0",
                s.getRiskLevel() != null ? riskLabel(s.getRiskLevel()) : "",
                s.getLastActivityAt() != null ? formatDateTime(s.getLastActivityAt()) : ""
        );
    }

    private static String riskLabel(final RiskLevel level) {
        return switch (level) {
            case RED -> "Riesgo alto";
            case YELLOW -> "Riesgo medio";
            case GREEN -> "Riesgo bajo";
        };
    }

    private String formatDateTime(final OffsetDateTime value) {
        return value.atZoneSameInstant(engineProperties.getZoneId()).format(DATE_TIME);
    }
}
