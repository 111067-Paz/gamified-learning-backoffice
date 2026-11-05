package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.services.SystemSettingService;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReportMeta;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.OrganizationNamePort;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds what a report says about itself for its file: title, a sentence
 * on what it holds, the organization logo and the facts of the run (date,
 * students, course). Each report type has its own wording.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExportReportMetaFactory {

    /** Label of the generation date. */
    static final String LABEL_GENERATED_AT = "Fecha de generación";

    /** Label of the number of students of a cohort report. */
    static final String LABEL_TOTAL_STUDENTS = "Total de alumnos";

    /** Label of the number of students of the students at risk report. */
    static final String LABEL_STUDENTS_AT_RISK = "Alumnos en riesgo";

    /** Label of the course. */
    static final String LABEL_COURSE = "Curso";

    /** Label of the number of rows of a report that lists no students. */
    static final String LABEL_RECORDS = "Registros";

    /** Course name shown when no service can tell it. */
    static final String COURSE_FALLBACK = "Curso sin nombre";

    /** Shown for the course of a platform-wide report. */
    static final String WHOLE_PLATFORM = "Toda la plataforma";

    /** Shown for the course of a report of one whole organization. */
    static final String WHOLE_ORGANIZATION = "Toda la organización";

    /** Note under the tables that show a risk level. */
    static final String RISK_NOTE = "Nivel de riesgo: indicador de "
            + "seguimiento que debe interpretarse junto con la evolución y "
            + "la última actividad del estudiante.";

    /** Tells how a course is called. */
    private final ExportNameResolver nameResolver;

    /** Reads the organization logo (SYS-07). */
    private final SystemSettingService systemSettingService;

    /** Tells the name of the organization (T01). */
    private final OrganizationNamePort organizationNamePort;

    /** Time zone of the report engine, used to write the date. */
    private final ReportEngineProperties engineProperties;

    /**
     * Reads the name and the logo of the organization of a job, before
     * the RLS read opens: the logo is in another schema, the name in T01.
     * A part that cannot be read is left out, never failing the report.
     * @param job export job that runs the report
     * @return the organization; each part is null when unknown
     */
    public ExportReportMeta.Organization findOrganization(
            final ExportJob job) {
        return new ExportReportMeta.Organization(nameOf(job), logoOf(job));
    }

    /**
     * Builds the title, description, organization and facts of a report.
     * @param job export job that runs the report
     * @param generatedAt instant the file is generated
     * @param rowCount number of rows the report holds
     * @param organization as {@link #findOrganization} read it
     * @return the information the file shows around its table
     */
    public ExportReportMeta build(final ExportJob job,
                                  final OffsetDateTime generatedAt,
                                  final int rowCount,
                                  final ExportReportMeta.Organization organization) {
        final ExportType type = job.getExportType();
        final String generated = ExportCells.formatDateTime(generatedAt,
                engineProperties.getZoneId());
        final List<ExportReportMeta.Item> info = new ArrayList<>();
        info.add(new ExportReportMeta.Item(LABEL_GENERATED_AT, generated));
        info.addAll(subjectItems(type, job, rowCount));
        return new ExportReportMeta(titleOf(type), descriptionOf(type),
                organization, generated, info)
                .withSheet(sheetNameOf(type), noteOf(type));
    }

    private String logoOf(final ExportJob job) {
        try {
            return systemSettingService
                    .findOrganizationLogo(job.getOrganizationId())
                    .orElse(null);
        } catch (RuntimeException unreadable) {
            log.warn("Could not read the logo for export job {}",
                    job.getId(), unreadable);
            return null;
        }
    }

    private String nameOf(final ExportJob job) {
        try {
            return organizationNamePort
                    .displayName(job.getOrganizationId()).orElse(null);
        } catch (RuntimeException unreadable) {
            log.warn("Could not read the name for export job {}",
                    job.getId(), unreadable);
            return null;
        }
    }

    // The facts that depend on what the report lists: students or records.
    private List<ExportReportMeta.Item> subjectItems(final ExportType type,
                                                     final ExportJob job,
                                                     final int rowCount) {
        final String count = String.valueOf(rowCount);
        return switch (type) {
            case COHORT_SUMMARY, TEACHER_PANEL -> List.of(
                    new ExportReportMeta.Item(LABEL_TOTAL_STUDENTS, count),
                    courseItem(job));
            case STUDENTS_AT_RISK -> List.of(
                    new ExportReportMeta.Item(LABEL_STUDENTS_AT_RISK, count),
                    courseItem(job));
            case DYNAMIC_METRICS -> List.of(
                    new ExportReportMeta.Item(LABEL_RECORDS, count),
                    courseItem(job));
            case PARAMETERS_AUDIT, AI_CONSUMPTION_METRICS -> List.of(
                    new ExportReportMeta.Item(LABEL_RECORDS, count));
        };
    }

    private ExportReportMeta.Item courseItem(final ExportJob job) {
        final String courseId = job.getCourseId();
        if (courseId == null) {
            return new ExportReportMeta.Item(LABEL_COURSE,
                    job.getOrganizationId() == null
                            ? WHOLE_PLATFORM : WHOLE_ORGANIZATION);
        }
        final String name = nameResolver.courseName(courseId)
                .filter(ExportCells::isUsableName)
                .orElse(COURSE_FALLBACK);
        return new ExportReportMeta.Item(LABEL_COURSE, name);
    }

    // Short name of the sheet of the spreadsheet (31 characters at most).
    private static String sheetNameOf(final ExportType type) {
        return switch (type) {
            case COHORT_SUMMARY -> "Resumen del curso";
            case TEACHER_PANEL -> "Panel docente";
            case STUDENTS_AT_RISK -> "Alumnos en riesgo";
            case PARAMETERS_AUDIT -> "Auditoría de parámetros";
            case DYNAMIC_METRICS -> "Métricas";
            case AI_CONSUMPTION_METRICS -> "Consumo de IA";
        };
    }

    // The note under the table of a spreadsheet, "Label: text", or empty.
    private static String noteOf(final ExportType type) {
        return switch (type) {
            case COHORT_SUMMARY, TEACHER_PANEL, STUDENTS_AT_RISK -> RISK_NOTE;
            case PARAMETERS_AUDIT, DYNAMIC_METRICS,
                 AI_CONSUMPTION_METRICS -> "";
        };
    }

    private static String titleOf(final ExportType type) {
        return switch (type) {
            case COHORT_SUMMARY -> "Reporte de intentos y desafíos por alumno";
            case TEACHER_PANEL -> "Reporte del panel docente";
            case STUDENTS_AT_RISK -> "Reporte de alumnos en riesgo académico";
            case PARAMETERS_AUDIT -> "Auditoría de parámetros globales";
            case DYNAMIC_METRICS -> "Reporte de métricas personalizado";
            case AI_CONSUMPTION_METRICS -> "Reporte de consumo de IA";
        };
    }

    private static String descriptionOf(final ExportType type) {
        return switch (type) {
            case COHORT_SUMMARY -> "Resumen de intentos, desafíos y nivel de "
                    + "riesgo de los estudiantes del curso.";
            case TEACHER_PANEL -> "Estado de cada alumno del curso: intentos, "
                    + "desafíos y nivel de riesgo, para saber a quién "
                    + "acompañar primero.";
            case STUDENTS_AT_RISK -> "Alumnos del curso con riesgo medio o "
                    + "alto, con sus intentos, desafíos y vidas agotadas.";
            case PARAMETERS_AUDIT -> "Historial de cambios de los parámetros "
                    + "globales: qué cambió, quién lo cambió y cuándo.";
            case DYNAMIC_METRICS -> "Métricas calculadas según la "
                    + "configuración elegida en el generador de reportes.";
            case AI_CONSUMPTION_METRICS ->
                    "Consumo de modelos de IA de la plataforma.";
        };
    }
}
