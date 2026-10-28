package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportFileNames;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.Set;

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

    /** Readable columns of the students at risk export. */
    private static final List<String> RISK_HEADERS = List.of("Alumno", "Curso", "Nivel de riesgo", "Intentos",
            "Intentos aprobados", "Intentos desaprobados", "Desafíos aprobados", "Desafíos desaprobados",
            "Vidas agotadas", "Última actividad");

    /** Readable columns of the dynamic metrics export. */
    private static final List<String> METRIC_HEADERS = List.of("Métrica", "Curso", "Valor", "Generado el");

    /** Name of the dynamic metrics summary row. */
    private static final String METRIC_SUMMARY = "Resumen de métricas dinámicas";

    /** Why the AI consumption export cannot be built yet. */
    static final String AI_NOT_AVAILABLE =
            "AI_CONSUMPTION_METRICS export is not available yet: AI consumption data from T07 is not integrated";

    /** Scope shown when the export covers every course or platform. */
    private static final String ALL_COURSES = "Todos los cursos";

    /** Result shown for a metric that was computed. */
    private static final String METRIC_OK = "Correcto";

    /** Label of a student whose name is unknown; the row number follows it. */
    private static final String STUDENT_FALLBACK = "Alumno ";

    /** Label of a course whose name is unknown. */
    private static final String COURSE_FALLBACK = "Curso sin nombre";

    /** Query service for cohort and student summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /** Limits, defaults and time zone of the report engine. */
    private final ReportEngineProperties engineProperties;

    /** Tells how the students and the courses are called. */
    private final ExportNameResolver nameResolver;

    /** Builds the rows of the parameters audit export. */
    private final ParameterAuditRows parameterAuditRows;

    /**
     * Resolves headers for the requested export type.
     *
     * @param type export type
     * @return list of column headers
     */
    public List<String> getHeaders(final ExportType type) {
        if (type == null) {
            return METRIC_HEADERS;
        }
        return switch (type) {
            case COHORT_SUMMARY, TEACHER_PANEL -> STUDENT_HEADERS;
            case STUDENTS_AT_RISK -> RISK_HEADERS;
            case PARAMETERS_AUDIT -> ParameterAuditRows.HEADERS;
            case AI_CONSUMPTION_METRICS -> List.of();
            case DYNAMIC_METRICS -> METRIC_HEADERS;
        };
    }

    /**
     * Gives the course name as a fragment of a file name.
     *
     * @param courseId course identifier, or null for a platform export
     * @return the slug of the course name, or empty when the name is unknown
     */
    public String getCourseFileLabel(final String courseId) {
        if (courseId == null) {
            return "";
        }
        return nameResolver.courseName(courseId)
                .filter(ExportCells::isUsableName)
                .map(ExportFileNames::slug)
                .orElse("");
    }

    /**
     * Builds data rows for the export type and scope.
     * @param type export type
     * @param courseId optional course identifier
     * @param generatedAt generation instant
     * @return tabular data rows
     * @throws UnsupportedOperationException for AI_CONSUMPTION_METRICS (no T07 data)
     */
    public List<List<String>> getRows(final ExportType type, final String courseId, final OffsetDateTime generatedAt) {
        return getRows(type, courseId, generatedAt, AuditHistoryFilter.NONE);
    }

    // The filters only apply to PARAMETERS_AUDIT; AI_CONSUMPTION_METRICS throws.
    /**
     * Builds data rows for the export type and scope.
     * @param type export type
     * @param courseId optional course identifier
     * @param generatedAt generation instant
     * @param auditFilter filters of a PARAMETERS_AUDIT export
     * @return tabular data rows
     */
    public List<List<String>> getRows(final ExportType type, final String courseId, final OffsetDateTime generatedAt,
                                      final AuditHistoryFilter auditFilter) {
        return getRows(type, courseId, generatedAt, auditFilter, OrganizationContext.TUP_ORGANIZATION_ID);
    }

    /**
     * Builds data rows for the export type, scope and organization of the job.
     * @param type export type
     * @param courseId optional course identifier
     * @param generatedAt generation instant
     * @param auditFilter filters of a PARAMETERS_AUDIT export
     * @param organizationId organization of the job; PARAMETERS_AUDIT reads
     *     only its history
     * @return tabular data rows
     */
    public List<List<String>> getRows(final ExportType type, final String courseId, final OffsetDateTime generatedAt,
                                      final AuditHistoryFilter auditFilter, final UUID organizationId) {
        if (type == null) {
            return List.of();
        }
        return switch (type) {
            case COHORT_SUMMARY, TEACHER_PANEL -> buildCohortRows(courseId, false);
            case STUDENTS_AT_RISK -> buildCohortRows(courseId, true);
            case PARAMETERS_AUDIT -> parameterAuditRows.build(auditFilter, organizationId);
            case AI_CONSUMPTION_METRICS -> throw new UnsupportedOperationException(AI_NOT_AVAILABLE);
            case DYNAMIC_METRICS -> {
                final String targetCourse = courseId != null ? courseLabel(courseId) : ALL_COURSES;
                yield List.of(List.of(METRIC_SUMMARY, targetCourse, METRIC_OK, formatDateTime(generatedAt)));
            }
        };
    }

    private List<List<String>> buildCohortRows(final String courseId, final boolean onlyAtRisk) {
        final List<List<String>> rows = new ArrayList<>();
        if (courseId == null) {
            return rows;
        }
        final List<StudentActivitySummaryDto> summaries = cohortSummaryQuery.getCohortSummary(courseId);
        if (summaries == null) {
            return rows;
        }
        final Map<String, String> studentNames = lookUpStudentNames(summaries);
        final Map<String, String> courseLabels = new HashMap<>();
        int position = 1;
        for (StudentActivitySummaryDto s : summaries) {
            if (onlyAtRisk && s.getRiskLevel() != RiskLevel.RED && s.getRiskLevel() != RiskLevel.YELLOW) {
                position++;
                continue;
            }
            final String summaryCourse = s.getCourseId() != null ? s.getCourseId() : courseId;
            final String student = studentLabel(s.getStudentId(), studentNames, position);
            final String course = courseLabels.computeIfAbsent(summaryCourse, this::courseLabel);
            rows.add(onlyAtRisk
                    ? StudentRows.riskRow(s, student, course, engineProperties.getZoneId())
                    : StudentRows.activityRow(s, student, course, engineProperties.getZoneId()));
            position++;
        }
        return rows;
    }

    private Map<String, String> lookUpStudentNames(final List<StudentActivitySummaryDto> summaries) {
        final Set<String> studentIds = new LinkedHashSet<>();
        for (StudentActivitySummaryDto s : summaries) {
            if (s.getStudentId() != null) {
                studentIds.add(s.getStudentId());
            }
        }
        if (studentIds.isEmpty()) {
            return Map.of();
        }
        final Map<String, String> names = nameResolver.studentNames(studentIds);
        return names != null ? names : Map.of();
    }

    private static String studentLabel(final String studentId, final Map<String, String> names,
                                       final int position) {
        final String name = studentId != null ? names.get(studentId) : null;
        return ExportCells.isUsableName(name) ? name : STUDENT_FALLBACK + position;
    }

    private String courseLabel(final String courseId) {
        return nameResolver.courseName(courseId)
                .filter(ExportCells::isUsableName)
                .orElse(COURSE_FALLBACK);
    }

    private String formatDateTime(final OffsetDateTime value) {
        return ExportCells.formatDateTime(value, engineProperties.getZoneId());
    }
}
