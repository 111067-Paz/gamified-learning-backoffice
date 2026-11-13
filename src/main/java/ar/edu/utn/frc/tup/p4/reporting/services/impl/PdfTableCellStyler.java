package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReportMeta;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.pdf.PdfPTable;

import java.awt.Color;
import java.util.Set;

/**
 * Applies optional PDF table column widths, unbroken token wrapping and
 * semantic foreground accents derived from {@link ExportReportMeta}.
 */
final class PdfTableCellStyler {

    /** Semantic green used for active, open and calibrated statuses. */
    private static final Color ACCENT_ACTIVE_COLOR = new Color(4, 120, 87);

    /** Semantic amber used for draft, pending and opening statuses. */
    private static final Color ACCENT_WARN_COLOR = new Color(180, 83, 9);

    /** Exact cell texts highlighted in semantic green. */
    private static final Set<String> ACTIVE_TEXTS =
            Set.of("Activo", "Activa · Calibrada");

    /** Exact cell texts highlighted in semantic amber. */
    private static final Set<String> WARN_TEXTS = Set.of(
            "Borrador", "Activa · Pendiente",
            "Activa · Sin calibrar", "Activa · Rechazada");

    /** Exact cell texts dimmed to muted grey. */
    private static final Set<String> MUTED_TEXTS =
            Set.of("Archivado", "Desactivada", "Sin ventana", "—");

    /** Prefix matching open enrollment windows. */
    private static final String OPEN_PREFIX = "Abierta";

    /** Prefix matching scheduled future enrollment openings. */
    private static final String OPENING_PREFIX = "Abre ";

    /** Prefix matching closed enrollment windows. */
    private static final String CLOSED_PREFIX = "Cerrada";

    /** Base font for regular data cells. */
    private final Font baseFont;

    /** Green bold font for positive status values. */
    private final Font activeFont;

    /** Amber bold font for warning status values. */
    private final Font warnFont;

    /** Muted grey font for inactive or closed values. */
    private final Font mutedFont;

    /** Unbroken token threshold over which soft line breaks are inserted. */
    private final int wrapTokensAt;

    /** Whether semantic foreground tinting is enabled. */
    private final boolean semanticAccents;

    private PdfTableCellStyler(final float fontSize,
                               final int maxTokenLen,
                               final boolean useAccents) {
        this.baseFont = FontFactory.getFont(
                FontFactory.HELVETICA, fontSize, Color.BLACK);
        this.activeFont = FontFactory.getFont(
                FontFactory.HELVETICA_BOLD, fontSize, ACCENT_ACTIVE_COLOR);
        this.warnFont = FontFactory.getFont(
                FontFactory.HELVETICA_BOLD, fontSize, ACCENT_WARN_COLOR);
        this.mutedFont = FontFactory.getFont(
                FontFactory.HELVETICA, fontSize, PdfStyle.MUTED_TEXT_COLOR);
        this.wrapTokensAt = maxTokenLen;
        this.semanticAccents = useAccents;
    }

    /** Creates cell styling rules for a PDF table from optional metadata.
     * @param meta report metadata holding wrap/accent flags, or null
     * @param fontSize base table body font size in points
     * @return configured styler instance */
    static PdfTableCellStyler from(final ExportReportMeta meta,
                                   final float fontSize) {
        if (meta == null) {
            return new PdfTableCellStyler(fontSize, 0, false);
        }
        return new PdfTableCellStyler(
                fontSize, meta.wrapTokensAt(), meta.semanticAccents());
    }

    /** Applies custom relative column weights if matching the table count.
     * @param table OpenPDF table target
     * @param meta report metadata carrying optional weights, or null
     * @param columnCount number of table columns */
    static void applyColumnWidths(final PdfPTable table,
                                  final ExportReportMeta meta,
                                  final int columnCount) {
        if (meta == null || meta.columnWidths().size() != columnCount) {
            return;
        }
        final float[] widths = new float[columnCount];
        for (int i = 0; i < columnCount; i++) {
            widths[i] = meta.columnWidths().get(i);
        }
        table.setWidths(widths);
    }

    /** Wraps long unbroken alphanumeric segments when token limit is active.
     * @param text normalized cell value
     * @return value ready for PDF cell phrasing */
    String formatText(final String text) {
        if (wrapTokensAt <= 0 || text.length() <= wrapTokensAt) {
            return text;
        }
        final StringBuilder wrapped = new StringBuilder(text.length());
        int run = 0;
        for (int i = 0; i < text.length(); i++) {
            final char ch = text.charAt(i);
            if (isBreakBoundary(ch)) {
                wrapped.append(ch);
                run = 0;
                continue;
            }
            if (run == wrapTokensAt) {
                wrapped.append('\n');
                run = 0;
            }
            wrapped.append(ch);
            run++;
        }
        return wrapped.toString();
    }

    /** Chooses the display font matching optional semantic status tinting.
     * @param value formatted cell string
     * @return appropriate OpenPDF font */
    Font fontFor(final String value) {
        if (!semanticAccents) {
            return baseFont;
        }
        if (ACTIVE_TEXTS.contains(value) || value.startsWith(OPEN_PREFIX)) {
            return activeFont;
        }
        if (WARN_TEXTS.contains(value) || value.startsWith(OPENING_PREFIX)) {
            return warnFont;
        }
        if (MUTED_TEXTS.contains(value) || value.startsWith(CLOSED_PREFIX)) {
            return mutedFont;
        }
        return baseFont;
    }

    private static boolean isBreakBoundary(final char ch) {
        return Character.isWhitespace(ch)
                || ch == '-' || ch == '_' || ch == '/';
    }
}
