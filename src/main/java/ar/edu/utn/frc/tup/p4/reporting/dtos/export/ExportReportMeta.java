package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import java.util.List;
import java.util.Objects;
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
public final class ExportReportMeta {

    /** Name of the report. */
    private final String title;

    /** One sentence on what the report holds. */
    private final String description;

    /** Organization logo as a base64 data URL, or empty. */
    private final String logoDataUrl;

    /** Generation date and time, formatted, for the footer. */
    private final String generatedAt;

    /** Labelled facts of this run, in the order they are shown. */
    private final List<Item> info;

    /**
     * Missing parts become empty, so a writer never sees a null.
     * The logo may stay null: it means "no logo".
     *
     * @param reportTitle name of the report
     * @param reportDescription one sentence on what the report holds
     * @param logo organization logo as a base64 data URL, or null
     * @param generated generation date and time, formatted
     * @param facts labelled facts of this run
     */
    public ExportReportMeta(final String reportTitle,
                            final String reportDescription,
                            final String logo,
                            final String generated,
                            final List<Item> facts) {
        this.title = Objects.requireNonNullElse(reportTitle, "");
        this.description = Objects.requireNonNullElse(reportDescription, "");
        this.logoDataUrl = logo;
        this.generatedAt = Objects.requireNonNullElse(generated, "");
        this.info = List.copyOf(Objects.requireNonNullElse(facts, List.of()));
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
