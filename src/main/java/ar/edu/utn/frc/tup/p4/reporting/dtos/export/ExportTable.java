package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import java.util.List;
import java.util.Set;

/**
 * Headers and rows of an export, with the columns that hold numbers.
 * Not a wire DTO: it never travels over HTTP nor Kafka.
 *
 * @param headers column headers
 * @param rows row cells, already formatted as text
 * @param numericColumns zero-based columns a spreadsheet may store as numbers
 */
public record ExportTable(List<String> headers, List<List<String>> rows, Set<Integer> numericColumns) {

    /** Missing parts become empty, so a writer never sees a null. */
    public ExportTable {
        headers = headers == null ? List.of() : headers;
        rows = rows == null ? List.of() : rows;
        numericColumns = numericColumns == null ? Set.of() : Set.copyOf(numericColumns);
    }

    /**
     * A table whose cells are all text.
     *
     * @param headers column headers
     * @param rows row cells
     * @return the table, with no numeric column
     */
    public static ExportTable of(final List<String> headers, final List<List<String>> rows) {
        return new ExportTable(headers, rows, Set.of());
    }
}
