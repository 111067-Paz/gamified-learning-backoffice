package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Formats one course snapshot into ten operational Spanish table cells
 * for Day-0/Day-1 ORGANIZATION_SUMMARY exports.
 */
final class OrganizationSummaryCellFormatter {

    /** Placeholder shown when optional course metadata is absent. */
    private static final String EM_DASH = "—";

    /** Percentage scale multiplier for capacity ratios. */
    private static final double PERCENT_SCALE = 100.0d;

    /** Full day format used for academic dates. */
    private static final DateTimeFormatter DAY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Compact day/month format used in enrollment window labels. */
    private static final DateTimeFormatter SHORT_DAY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM");

    /** Spanish labels keyed by normalized cohort lifecycle status. */
    private static final Map<String, String> STATUS_LABELS = Map.of(
            "ACTIVE", "Activo",
            "DRAFT", "Borrador",
            "ARCHIVED", "Archivado");

    /** Spanish labels keyed by normalized course delivery modality. */
    private static final Map<String, String> MODALITY_LABELS = Map.of(
            "IN_PERSON", "Presencial",
            "PRESENCIAL", "Presencial",
            "VIRTUAL", "Virtual",
            "ONLINE", "Virtual",
            "HYBRID", "Híbrida",
            "HIBRIDA", "Híbrida",
            "HÍBRIDA", "Híbrida");

    /** Spanish labels keyed by normalized course visibility setting. */
    private static final Map<String, String> VISIBILITY_LABELS = Map.of(
            "PUBLIC", "Pública",
            "PUBLICA", "Pública",
            "PÚBLICA", "Pública",
            "PRIVATE", "Privada",
            "PRIVADA", "Privada",
            "INVITE_ONLY", "Por invitación",
            "INVITATION", "Por invitación",
            "SOLO_INVITACION", "Por invitación");

    /** Spanish labels keyed by normalized LLM calibration status. */
    private static final Map<String, String> CALIBRATION_LABELS = Map.of(
            "APPROVED", "Calibrada",
            "REJECTED", "Rechazada",
            "PENDING", "Pendiente");

    private OrganizationSummaryCellFormatter() {
    }

    /** Formats a single course into the ten columns of {@code HEADERS}.
     * @param course course metadata and roster count
     * @param today effective current date in the organization time zone
     * @return immutable ten-cell row list */
    static List<String> formatRow(final CourseSummaryItemDto course,
                                  final LocalDate today) {
        return List.of(
                subjectText(course),
                cohortText(course),
                statusLabel(course.getStatus()),
                courseDates(course.getStartDate(), course.getEndDate()),
                lookupOrTrimmed(course.getModality(), MODALITY_LABELS),
                lookupOrTrimmed(course.getVisibility(), VISIBILITY_LABELS),
                enrollmentWindow(course, today),
                enrollmentCapacity(course),
                aiCalibrationLabel(course),
                orDash(course.getGitOrganization()));
    }

    private static String subjectText(final CourseSummaryItemDto course) {
        if (!isBlank(course.getSubjectName())) {
            return course.getSubjectName().trim();
        }
        return orDash(course.getName());
    }

    private static String cohortText(final CourseSummaryItemDto course) {
        if (!isBlank(course.getCohortLabel())) {
            return course.getCohortLabel().trim();
        }
        return orDash(course.getCohort());
    }

    private static String statusLabel(final String status) {
        if (isBlank(status)) {
            return EM_DASH;
        }
        return STATUS_LABELS.getOrDefault(upper(status), EM_DASH);
    }

    private static String lookupOrTrimmed(final String raw,
                                          final Map<String, String> mapping) {
        if (isBlank(raw)) {
            return EM_DASH;
        }
        return mapping.getOrDefault(upper(raw), raw.trim());
    }

    private static String courseDates(
            final LocalDate start, final LocalDate end) {
        if (start != null && end != null) {
            return start.format(DAY_FORMAT) + " - " + end.format(DAY_FORMAT);
        }
        if (start != null) {
            return "Desde " + start.format(DAY_FORMAT);
        }
        if (end != null) {
            return "Hasta " + end.format(DAY_FORMAT);
        }
        return EM_DASH;
    }

    private static String enrollmentWindow(
            final CourseSummaryItemDto course, final LocalDate today) {
        final LocalDate start = course.getEnrollmentStartDate();
        final LocalDate deadline = course.getEnrollmentDeadline();
        if (start == null && deadline == null) {
            return "Sin ventana";
        }
        if (deadline != null && today.isAfter(deadline)) {
            return "Cerrada (" + deadline.format(SHORT_DAY_FORMAT) + ")";
        }
        if (start != null && today.isBefore(start)) {
            return "Abre " + start.format(DAY_FORMAT);
        }
        if (deadline != null) {
            return "Abierta (hasta " + deadline.format(SHORT_DAY_FORMAT) + ")";
        }
        return "Abierta (desde " + start.format(SHORT_DAY_FORMAT) + ")";
    }

    private static String enrollmentCapacity(final CourseSummaryItemDto course) {
        final Integer enrolled = course.getEnrolledStudents();
        final Integer max = course.getMaxStudents();
        if (enrolled != null && max != null && max > 0) {
            final long pct = Math.round(enrolled * PERCENT_SCALE / max);
            return enrolled + " / " + max + " (" + pct + "%)";
        }
        if (enrolled != null) {
            return enrolled + " / Sin cupo";
        }
        if (max != null && max > 0) {
            return EM_DASH + " / " + max;
        }
        return EM_DASH;
    }

    private static String aiCalibrationLabel(final CourseSummaryItemDto course) {
        if (course.getAiEnabled() == null) {
            return EM_DASH;
        }
        if (!course.getAiEnabled()) {
            return "Desactivada";
        }
        final String status = course.getCalibrationStatus();
        if (isBlank(status)) {
            return "Activa · Sin calibrar";
        }
        return "Activa · " + CALIBRATION_LABELS.getOrDefault(
                upper(status), status.trim());
    }

    private static String orDash(final String value) {
        return isBlank(value) ? EM_DASH : value.trim();
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }

    private static String upper(final String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
