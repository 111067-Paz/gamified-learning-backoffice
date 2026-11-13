package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReportMeta;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.OrganizationSummaryFiltersDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.organization.OrganizationReportProfile;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.OrganizationSummaryReportAssembler.ExternalContext;

import java.text.MessageFormat;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Formats localized subtitles and primary KPI cards for
 * ORGANIZATION_SUMMARY exports.
 */
final class OrganizationSummaryKpiFormatter {

    /** Em dash shown when an operational aggregate has no data. */
    private static final String EM_DASH = "—";

    /** Bullet separator between non-zero metric parts inside one card. */
    private static final String PART_SEPARATOR = " · ";

    /** Active lifecycle status code for courses. */
    private static final String STATUS_ACTIVE = "ACTIVE";

    /** Draft lifecycle status code for courses. */
    private static final String STATUS_DRAFT = "DRAFT";

    /** Modality aliases treated as in-person courses. */
    private static final Set<String> IN_PERSON_MODES =
            Set.of("IN_PERSON", "PRESENCIAL");

    /** Modality aliases treated as virtual courses. */
    private static final Set<String> VIRTUAL_MODES =
            Set.of("VIRTUAL", "ONLINE");

    /** Modality aliases treated as hybrid courses. */
    private static final Set<String> HYBRID_MODES =
            Set.of("HYBRID", "HIBRIDA", "HÍBRIDA");

    /** Visibility aliases treated as public courses. */
    private static final Set<String> PUBLIC_VISIBILITIES =
            Set.of("PUBLIC", "PUBLICA", "PÚBLICA");

    /** Visibility aliases treated as private courses. */
    private static final Set<String> PRIVATE_VISIBILITIES =
            Set.of("PRIVATE", "PRIVADA");

    /** Visibility aliases treated as invite-only courses. */
    private static final Set<String> INVITE_VISIBILITIES =
            Set.of("INVITE_ONLY", "INVITATION", "SOLO_INVITACION");

    /** Day format shared by report period KPIs. */
    private static final DateTimeFormatter DAY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Timestamp format used in the institutional cover subtitle. */
    private static final DateTimeFormatter GENERATED_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private OrganizationSummaryKpiFormatter() {
    }

    /** Builds the contextual subtitle below the report description.
     * @param context external metadata from T01, PAR-26, SYS-02 and T05
     * @param texts localized report labels
     * @param zone effective organization time zone
     * @param generatedAt report generation timestamp
     * @return formatted single-line subtitle */
    static String buildSubtitle(final ExternalContext context,
                                final ReportTexts texts,
                                final ZoneId zone,
                                final OffsetDateTime generatedAt) {
        final String orgText = formatOrgIdentity(
                context != null ? context.profile() : null);
        final List<String> domains = context != null && context.domains() != null
                ? context.domains() : List.of();
        final String domainsText = domains.isEmpty()
                ? texts.get("subtitle.no_restrictions")
                : String.join(", ", domains);
        final OffsetDateTime baseTime = generatedAt != null
                ? generatedAt : OffsetDateTime.now(ZoneOffset.UTC);
        final String formattedTime = baseTime.atZoneSameInstant(zone)
                .format(GENERATED_FORMAT);
        return MessageFormat.format(
                texts.get("subtitle.organization_summary"),
                orgText, domainsText, zone.getId(), formattedTime);
    }

    /** Builds the four primary KPI cards for the cover header.
     * @param filters report period filters
     * @param courses selected courses with enriched fields
     * @param texts localized report labels
     * @return immutable list of four primary KPI cards */
    static List<ExportReportMeta.Item> buildPrimaryCards(
            final OrganizationSummaryFiltersDto filters,
            final List<CourseSummaryItemDto> courses,
            final ReportTexts texts) {
        return List.of(
                new ExportReportMeta.Item(
                        texts.get("kpi.report_period"),
                        formatPeriod(filters)),
                new ExportReportMeta.Item(
                        texts.get("kpi.course_offering"),
                        formatCourseOffering(courses, texts)),
                new ExportReportMeta.Item(
                        texts.get("kpi.modality"),
                        formatModalities(courses, texts)),
                new ExportReportMeta.Item(
                        texts.get("kpi.visibility"),
                        formatVisibilities(courses, texts)));
    }

    private static String formatOrgIdentity(
            final OrganizationReportProfile profile) {
        if (profile == null || isBlank(profile.getSlug())) {
            return EM_DASH;
        }
        final String slug = profile.getSlug().trim();
        if (isBlank(profile.getStatus())) {
            return slug;
        }
        return slug + " (" + profile.getStatus().trim() + ")";
    }

    private static String formatPeriod(
            final OrganizationSummaryFiltersDto filters) {
        if (filters == null || filters.getFrom() == null
                || filters.getTo() == null) {
            return EM_DASH;
        }
        return filters.getFrom().format(DAY_FORMAT) + " - "
                + filters.getTo().format(DAY_FORMAT);
    }

    private static String formatCourseOffering(
            final List<CourseSummaryItemDto> courses,
            final ReportTexts texts) {
        int active = 0;
        int draft = 0;
        for (final CourseSummaryItemDto course : courses) {
            final String status = upper(course.getStatus());
            if (STATUS_ACTIVE.equals(status)) {
                active++;
            } else if (STATUS_DRAFT.equals(status)) {
                draft++;
            }
        }
        return MessageFormat.format(
                texts.get("kpi.course_offering_value"),
                courses.size(), active, draft);
    }

    private static String formatModalities(
            final List<CourseSummaryItemDto> courses,
            final ReportTexts texts) {
        int inPerson = 0;
        int virtual = 0;
        int hybrid = 0;
        for (final CourseSummaryItemDto course : courses) {
            final String modality = upper(course.getModality());
            if (IN_PERSON_MODES.contains(modality)) {
                inPerson++;
            } else if (VIRTUAL_MODES.contains(modality)) {
                virtual++;
            } else if (HYBRID_MODES.contains(modality)) {
                hybrid++;
            }
        }
        final List<String> parts = new ArrayList<>();
        appendBucket(parts, inPerson, texts.get("kpi.modality.in_person"));
        appendBucket(parts, virtual, texts.get("kpi.modality.virtual"));
        appendBucket(parts, hybrid, texts.get("kpi.modality.hybrid"));
        return parts.isEmpty() ? EM_DASH : String.join(PART_SEPARATOR, parts);
    }

    private static String formatVisibilities(
            final List<CourseSummaryItemDto> courses,
            final ReportTexts texts) {
        int open = 0;
        int restricted = 0;
        int invite = 0;
        for (final CourseSummaryItemDto course : courses) {
            final String visibility = upper(course.getVisibility());
            if (PUBLIC_VISIBILITIES.contains(visibility)) {
                open++;
            } else if (PRIVATE_VISIBILITIES.contains(visibility)) {
                restricted++;
            } else if (INVITE_VISIBILITIES.contains(visibility)) {
                invite++;
            }
        }
        final List<String> parts = new ArrayList<>();
        appendBucket(parts, open, texts.get("kpi.visibility.public"));
        appendBucket(parts, restricted, texts.get("kpi.visibility.private"));
        appendBucket(parts, invite, texts.get("kpi.visibility.invite_only"));
        return parts.isEmpty() ? EM_DASH : String.join(PART_SEPARATOR, parts);
    }

    private static void appendBucket(final List<String> parts,
                                     final int count,
                                     final String label) {
        if (count > 0) {
            parts.add(count + " " + label);
        }
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }

    private static String upper(final String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
