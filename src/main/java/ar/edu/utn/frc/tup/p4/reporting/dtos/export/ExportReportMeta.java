package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import java.util.List;
import java.util.Objects;

/**
 * What a report says about itself, so a file is more than a bare table: its
 * title, what it is about, the organization logo and the facts of this run
 * (generation date, how many students, which course). Not a wire DTO: it never
 * travels over HTTP nor Kafka, and only the PDF writer draws it.
 *
 * @param title name of the report
 * @param description one sentence on what the report holds
 * @param logoDataUrl organization logo as a base64 data URL, or null when it has none
 * @param generatedAt generation date and time, already formatted, for the page footer
 * @param info labelled facts of this run, in the order they are shown
 */
public record ExportReportMeta(String title, String description, String logoDataUrl, String generatedAt,
                               List<Item> info) {

    /** Missing parts become empty, so a writer never sees a null list or a null text. */
    public ExportReportMeta {
        title = Objects.requireNonNullElse(title, "");
        description = Objects.requireNonNullElse(description, "");
        generatedAt = Objects.requireNonNullElse(generatedAt, "");
        info = List.copyOf(Objects.requireNonNullElse(info, List.of()));
    }

    /**
     * One labelled fact of a report run.
     *
     * @param label what the fact is, e.g. "Total de alumnos"
     * @param value the fact, already formatted as text
     */
    public record Item(String label, String value) {

        /** A fact always has both texts. */
        public Item {
            label = Objects.requireNonNullElse(label, "");
            value = Objects.requireNonNullElse(value, "");
        }
    }
}
