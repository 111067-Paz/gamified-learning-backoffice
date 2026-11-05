package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.Accessors;

/**
 * What a report says about itself. Not a wire DTO: only the PDF draws it.
 * Immutable; the accessors are fluent ({@code title()}).
 */
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode
@ToString
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ExportReportMeta {

    /** Name of the report. */
    private final String title;

    /** One sentence on what the report holds. */
    private final String description;

    /** Name and logo of the organization. */
    private final Organization organization;

    /** Generation date and time, formatted, for the footer. */
    private final String generatedAt;

    /** Labelled facts of this run, in the order they are shown. */
    private final List<Item> info;

    /** Short name of the sheet of a spreadsheet, or empty. */
    private final String sheetName;

    /** Note shown under the table of a spreadsheet, or empty. */
    private final String note;

    /** Language of the texts around the table: es, en or pt. */
    private final String language;

    /**
     * Missing parts become empty, so a writer never sees a null.
     * @param reportTitle name of the report
     * @param reportDescription one sentence on what the report holds
     * @param reportOrganization name and logo of the organization
     * @param generated generation date and time, formatted
     * @param facts labelled facts of this run
     */
    public ExportReportMeta(final String reportTitle,
                            final String reportDescription,
                            final Organization reportOrganization,
                            final String generated,
                            final List<Item> facts) {
        this(orEmpty(reportTitle), orEmpty(reportDescription),
                Objects.requireNonNullElse(reportOrganization,
                        Organization.NONE),
                orEmpty(generated),
                List.copyOf(Objects.requireNonNullElse(facts, List.of())),
                "", "", "es");
    }

    /**
     * The same report with the sheet name and the note of a spreadsheet.
     * @param sheet short name of the sheet, or null
     * @param footnote note under the table, "Label: text", or null
     * @return a copy that carries them
     */
    public ExportReportMeta withSheet(final String sheet,
                                      final String footnote) {
        return new ExportReportMeta(title, description, organization,
                generatedAt, info, orEmpty(sheet), orEmpty(footnote),
                language);
    }

    /**
     * The same report with the language of the texts around its table.
     * @param lang es, en or pt
     * @return a copy that carries it
     */
    public ExportReportMeta withLanguage(final String lang) {
        return new ExportReportMeta(title, description, organization,
                generatedAt, info, sheetName, note, lang);
    }

    private static String orEmpty(final String text) {
        return Objects.requireNonNullElse(text, "");
    }

    /**
     * The organization a report belongs to, as its header shows it. Either
     * part is null when it is not known. Immutable.
     */
    @Getter
    @Accessors(fluent = true)
    @EqualsAndHashCode
    @ToString
    public static final class Organization {

        /** An organization of which nothing is known. */
        public static final Organization NONE = new Organization(null, null);

        /** Name the organization shows to its users, or null. */
        private final String name;

        /** Logo as a base64 data URL, or null. */
        private final String logoDataUrl;

        /**
         * Builds the organization of a report.
         *
         * @param organizationName name the organization shows, or null
         * @param logo logo as a base64 data URL, or null
         */
        public Organization(final String organizationName, final String logo) {
            this.name = organizationName;
            this.logoDataUrl = logo;
        }
    }

    /** One labelled fact of a report run. Immutable. */
    @Getter
    @Accessors(fluent = true)
    @EqualsAndHashCode
    @ToString
    public static final class Item {

        /** What the fact is, e.g. "Total de alumnos". */
        private final String label;

        /** The fact, already formatted as text. */
        private final String value;

        /**
         * A fact always has both texts.
         *
         * @param factLabel what the fact is
         * @param factValue the fact, already formatted as text
         */
        public Item(final String factLabel, final String factValue) {
            this.label = Objects.requireNonNullElse(factLabel, "");
            this.value = Objects.requireNonNullElse(factValue, "");
        }
    }
}
