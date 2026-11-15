package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.services.SystemSettingService;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReportMeta;
import ar.edu.utn.frc.tup.p4.reporting.configs.CourseVerificationMode;
import ar.edu.utn.frc.tup.p4.reporting.configs.OrganizationSummaryProperties;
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

    /** Tells how a course is called. */
    private final ExportNameResolver nameResolver;

    /** Reads the organization logo (SYS-07). */
    private final SystemSettingService systemSettingService;

    /** Tells the name of the organization (T01). */
    private final OrganizationNamePort organizationNamePort;

    /** Time zone of the report engine, used to write the date. */
    private final ReportEngineProperties engineProperties;

    /** Tells whether the courses of an organization summary were verified. */
    private final OrganizationSummaryProperties summaryProperties;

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
        final ReportTexts texts = ReportTexts.of(job.getLanguage());
        final String generated = ExportCells.formatDateTime(generatedAt,
                engineProperties.getZoneId());
        final List<ExportReportMeta.Item> info = new ArrayList<>();
        info.add(new ExportReportMeta.Item(
                texts.get("label.generated_at"), generated));
        info.addAll(subjectItems(texts, type, job, rowCount));
        return new ExportReportMeta(texts.get("title", type.name()),
                texts.get("description", type.name()), organization,
                generated, info)
                .withSheet(texts.get("sheet", type.name()), noteOf(texts, type))
                .withLanguage(ReportTexts.normalize(job.getLanguage()));
    }

    private String logoOf(final ExportJob job) {
        try {
            return systemSettingService
                    .findOrganizationLogo(job.getOrganizationId())
                    .map(logo -> ReportLogoPng.toPngDataUrl(
                            logo, job.getOrganizationId()))
                    .or(() -> organizationNamePort.logoDataUrl(
                            job.getOrganizationId()))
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
    private List<ExportReportMeta.Item> subjectItems(final ReportTexts texts,
                                                     final ExportType type,
                                                     final ExportJob job,
                                                     final int rowCount) {
        final String count = String.valueOf(rowCount);
        return switch (type) {
            case COHORT_SUMMARY, TEACHER_PANEL -> List.of(
                    new ExportReportMeta.Item(
                            texts.get("label.total_students"), count),
                    courseItem(texts, job));
            case STUDENTS_AT_RISK -> List.of(
                    new ExportReportMeta.Item(
                            texts.get("label.students_at_risk"), count),
                    courseItem(texts, job));
            case DYNAMIC_METRICS -> List.of(
                    new ExportReportMeta.Item(
                            texts.get("label.records"), count),
                    courseItem(texts, job));
            case PARAMETERS_AUDIT, AI_CONSUMPTION_METRICS -> List.of(
                    new ExportReportMeta.Item(
                            texts.get("label.records"), count));
            case ORGANIZATION_SUMMARY -> List.of(
                    new ExportReportMeta.Item(
                            texts.get("label.courses"), count));
        };
    }

    private ExportReportMeta.Item courseItem(final ReportTexts texts,
                                             final ExportJob job) {
        final String courseId = job.getCourseId();
        final String label = texts.get("label.course");
        if (courseId == null) {
            return new ExportReportMeta.Item(label, texts.get(
                    job.getOrganizationId() == null
                            ? "course.whole_platform"
                            : "course.whole_organization"));
        }
        final String name = nameResolver.courseName(courseId)
                .filter(ExportCells::isUsableName)
                .orElse(texts.get("course.fallback"));
        return new ExportReportMeta.Item(label, name);
    }

    // The note under the table of a spreadsheet, "Label: text", or empty.
    private String noteOf(final ReportTexts texts,
                                 final ExportType type) {
        return switch (type) {
            case COHORT_SUMMARY, TEACHER_PANEL, STUDENTS_AT_RISK ->
                    texts.get("note.risk");
            // Verified courses need no warning; only the mode off keeps it.
            case ORGANIZATION_SUMMARY -> summaryProperties.getCourseVerification()
                    == CourseVerificationMode.OFF ? texts.get("note.organization_summary") : "";
            case PARAMETERS_AUDIT, DYNAMIC_METRICS,
                 AI_CONSUMPTION_METRICS -> "";
        };
    }
}
