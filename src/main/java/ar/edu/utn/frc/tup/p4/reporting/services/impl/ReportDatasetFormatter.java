package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportFileNames;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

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

    /** Readable columns of the parameters audit export. */
    private static final List<String> AUDIT_HEADERS = List.of("Clave", "Versión", "Valor", "Motivo",
            "Modificado por", "Fecha");

    /** Readable columns of the AI consumption metrics export. */
    private static final List<String> AI_METRIC_HEADERS = List.of("Métrica", "Ámbito", "Valor", "Generado el");

    /** Readable columns of the dynamic metrics export. */
    private static final List<String> METRIC_HEADERS = List.of("Métrica", "Curso", "Valor", "Generado el");

    /** Date and time shape of the exported cells, e.g. 08/10/2026 09:00. */
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Name of the dynamic metrics summary row. */
    private static final String METRIC_SUMMARY = "Resumen de métricas dinámicas";

    /** Name of the AI consumption metrics summary row. */
    private static final String AI_METRIC_SUMMARY = "Consumo total estimado LLM";

    /** Scope shown when the export covers every course or platform. */
    private static final String ALL_COURSES = "Todos los cursos";

    /** Result shown for a metric that was computed. */
    private static final String METRIC_OK = "Correcto";

    /** Label of a student whose name is unknown; the row number follows it. */
    private static final String STUDENT_FALLBACK = "Alumno ";

    /** Label of a course whose name is unknown. */
    private static final String COURSE_FALLBACK = "Curso sin nombre";

    /** An identifier written as a UUID, which must never reach a cell. */
    private static final Pattern UUID_LIKE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** Query service for cohort and student summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /** Limits, defaults and time zone of the report engine. */
    private final ReportEngineProperties engineProperties;

    /** Tells how the students and the courses are called. */
    private final ExportNameResolver nameResolver;

    /** Repository for parameter history records. */
    private final GlobalParameterHistoryRepository parameterHistoryRepository;

    /** Jackson object mapper for parameter value serialization. */
    private final ObjectMapper objectMapper;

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
            case PARAMETERS_AUDIT -> AUDIT_HEADERS;
            case AI_CONSUMPTION_METRICS -> AI_METRIC_HEADERS;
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
                .filter(ReportDatasetFormatter::isUsableName)
                .map(ExportFileNames::slug)
                .orElse("");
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
        if (type == null) {
            return List.of();
        }
        return switch (type) {
            case COHORT_SUMMARY, TEACHER_PANEL -> buildCohortRows(courseId, false, generatedAt);
            case STUDENTS_AT_RISK -> buildCohortRows(courseId, true, generatedAt);
            case PARAMETERS_AUDIT -> buildAuditRows(generatedAt);
            case AI_CONSUMPTION_METRICS -> buildAiConsumptionRows(courseId, generatedAt);
            case DYNAMIC_METRICS -> {
                final String targetCourse = courseId != null ? courseLabel(courseId) : ALL_COURSES;
                yield List.of(List.of(METRIC_SUMMARY, targetCourse, METRIC_OK, formatDateTime(generatedAt)));
            }
        };
    }

    private List<List<String>> buildCohortRows(final String courseId, final boolean onlyAtRisk,
                                               final OffsetDateTime generatedAt) {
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
                    ? buildRiskStudentRow(s, student, course)
                    : buildStudentRow(s, student, course));
            position++;
        }
        return rows;
    }

    private List<List<String>> buildAuditRows(final OffsetDateTime generatedAt) {
        final List<List<String>> rows = new ArrayList<>();
        final List<GlobalParameterHistory> histories = parameterHistoryRepository != null
                ? parameterHistoryRepository.findAllByOrderByUpdatedAtDesc() : null;
        if (histories != null && !histories.isEmpty()) {
            for (GlobalParameterHistory h : histories) {
                final String formattedDate = h.getUpdatedAt() != null ? h.getUpdatedAt().format(DATE_TIME) : "";
                final String updatedBy = h.getUpdatedBy() != null && !UUID_LIKE.matcher(h.getUpdatedBy()).find()
                        ? h.getUpdatedBy() : "Administrador";
                final String safeValue = serializeParameterValue(h.getValue());
                rows.add(List.of(
                        h.getParamKey() != null ? h.getParamKey() : "",
                        h.getVersion() != null ? String.valueOf(h.getVersion()) : "",
                        safeValue,
                        h.getReason() != null ? h.getReason() : "",
                        updatedBy,
                        formattedDate
                ));
            }
        }
        return rows;
    }

    private List<List<String>> buildAiConsumptionRows(final String courseId, final OffsetDateTime generatedAt) {
        final String targetScope = courseId != null ? courseLabel(courseId) : ALL_COURSES;
        return List.of(List.of("Consumo estimado LLM (Sin registros de eventos)", targetScope, "0 tokens", formatDateTime(generatedAt)));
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
        return isUsableName(name) ? name : STUDENT_FALLBACK + position;
    }

    private String courseLabel(final String courseId) {
        return nameResolver.courseName(courseId)
                .filter(ReportDatasetFormatter::isUsableName)
                .orElse(COURSE_FALLBACK);
    }

    private static boolean isUsableName(final String name) {
        return name != null && !name.isBlank() && !UUID_LIKE.matcher(name).find();
    }

    private List<String> buildStudentRow(final StudentActivitySummaryDto s, final String student,
                                         final String course) {
        return List.of(
                student,
                course,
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

    private List<String> buildRiskStudentRow(final StudentActivitySummaryDto s, final String student,
                                             final String course) {
        return List.of(
                student,
                course,
                s.getRiskLevel() != null ? riskLabel(s.getRiskLevel()) : "",
                s.getAttempts() != null ? String.valueOf(s.getAttempts()) : "0",
                s.getPassed() != null ? String.valueOf(s.getPassed()) : "0",
                s.getFailed() != null ? String.valueOf(s.getFailed()) : "0",
                s.getChallengesPassed() != null ? String.valueOf(s.getChallengesPassed()) : "0",
                s.getChallengesFailed() != null ? String.valueOf(s.getChallengesFailed()) : "0",
                s.getLivesExhausted() != null ? String.valueOf(s.getLivesExhausted()) : "0",
                s.getLastActivityAt() != null ? formatDateTime(s.getLastActivityAt()) : ""
        );
    }

    private String serializeParameterValue(final Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String stringValue) {
            return stringValue;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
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
