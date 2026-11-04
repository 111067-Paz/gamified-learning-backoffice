package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReportMeta;
import ar.edu.utn.frc.tup.p4.reporting.services.PdfStreamGenerator;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.ExceptionConverter;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@link PdfStreamGenerator} using OpenPDF with the built-in Helvetica font.
 * Known limit: Helvetica is not embedded and uses WinAnsi (Latin-1), so
 * characters outside it (emoji, CJK, some symbols) are dropped from cells.
 * A report that carries its information is drawn with a header (logo), a title, a
 * description, a card with the facts of the run and a footer with the page number.
 * The logo is drawn only when it is a PNG: OpenPDF cannot read SVG or WebP, so a
 * logo in those formats leaves the header without image instead of failing the report.
 */
@Service
@NoArgsConstructor
public class PdfStreamGeneratorImpl implements PdfStreamGenerator {

    /** Font size for report table headers. */
    private static final float HEADER_FONT_SIZE = 9f;

    /** Font size for report table data cells. */
    private static final float DATA_FONT_SIZE = 8f;

    /** Padding of a header cell, in points. */
    private static final float HEADER_PADDING = 6f;

    /** Padding of a data cell, in points. */
    private static final float DATA_PADDING = 5f;

    /** Margin of every page side, in points. */
    private static final float PAGE_MARGIN = 20f;

    /** Bottom margin of a report with a footer, in points: it leaves room for the footer line. */
    private static final float FOOTER_MARGIN = 44f;

    /** Space above the table, in points. */
    private static final float TABLE_SPACING = 10f;

    /** Width of the table, as a percentage of the page. */
    private static final float FULL_WIDTH = 100f;

    /** Background color for table headers. */
    private static final Color HEADER_BACKGROUND = new Color(240, 244, 248);

    /** Header cell text color. */
    private static final Color HEADER_TEXT_COLOR = new Color(30, 41, 59);

    /** Table border color. */
    private static final Color BORDER_COLOR = new Color(203, 213, 225);

    /** Color of the secondary text: the description, the labels and the footer. */
    private static final Color MUTED_TEXT_COLOR = new Color(100, 116, 139);

    /** Color of the report title. */
    private static final Color TITLE_COLOR = new Color(15, 23, 42);

    /** Color of the rule under the page header and above the footer. */
    private static final Color RULE_COLOR = new Color(71, 85, 105);

    /** Font size of the report title. */
    private static final float TITLE_FONT_SIZE = 20f;

    /** Font size of the report description. */
    private static final float DESCRIPTION_FONT_SIZE = 11f;

    /** Font size of the word shown at the right of the page header. */
    private static final float BRAND_FONT_SIZE = 13f;

    /** Font size of the label of a fact of the run. */
    private static final float INFO_LABEL_FONT_SIZE = 9f;

    /** Font size of the value of a fact of the run. */
    private static final float INFO_VALUE_FONT_SIZE = 12f;

    /** Font size of the footer. */
    private static final float FOOTER_FONT_SIZE = 8f;

    /** Padding of a fact of the run, in points. */
    private static final float INFO_PADDING = 10f;

    /** Tallest the logo is drawn, in points. */
    private static final float LOGO_MAX_HEIGHT = 36f;

    /** Widest the logo is drawn, in points. */
    private static final float LOGO_MAX_WIDTH = 160f;

    /** Space between the page header and the title, in points. */
    private static final float TITLE_SPACING_BEFORE = 16f;

    /** Space between the description and the card of facts, in points. */
    private static final float DESCRIPTION_SPACING_AFTER = 10f;

    /** Space under the card of facts, in points. */
    private static final float INFO_SPACING_AFTER = 6f;

    /** Distance from the bottom edge of the page to the footer line, in points. */
    private static final float FOOTER_RULE_Y = 36f;

    /** Distance from the bottom edge of the page to the footer text, in points. */
    private static final float FOOTER_TEXT_Y = 24f;

    /** Room reserved for the total number of pages, in points. */
    private static final float TOTAL_PAGES_WIDTH = 18f;

    /** Height of the template that holds the total number of pages, in points. */
    private static final float TOTAL_PAGES_HEIGHT = 12f;

    /** Gap between "de" and the total number of pages, in points. */
    private static final float TOTAL_PAGES_GAP = 2f;

    /** Word shown at the right of the page header. */
    private static final String BRAND_WORD = "Reporte";

    /** Shown in a report that has no row. */
    private static final String NO_RECORDS = "No hay registros para mostrar.";

    /** Logo as the system setting stores it: a base64 data URL of an image. */
    private static final Pattern LOGO_DATA_URL = Pattern.compile("^data:image/([a-z+]+);base64,([A-Za-z0-9+/=]+)$");

    /**
     * {@inheritDoc}
     */
    @Override
    public void writePdf(final List<String> headers,
                         final List<List<String>> rows,
                         final OutputStream outputStream) throws IOException {
        writePdf(null, headers, rows, outputStream);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writePdf(final ExportReportMeta meta,
                         final List<String> headers,
                         final List<List<String>> rows,
                         final OutputStream outputStream) throws IOException {
        if (outputStream == null) {
            throw new IllegalArgumentException("OutputStream must not be null");
        }
        final boolean framed = meta != null;
        try (Document document = new Document(PageSize.A4.rotate(),
                PAGE_MARGIN, PAGE_MARGIN, PAGE_MARGIN, framed ? FOOTER_MARGIN : PAGE_MARGIN)) {
            final PdfWriter writer = PdfWriter.getInstance(document, outputStream);
            if (framed) {
                writer.setPageEvent(new FooterEvent(meta));
            }
            document.open();
            if (framed) {
                addCover(document, meta);
            }
            final int columnCount = resolveColumnCount(headers, rows);
            if (columnCount == 0 || rows == null || rows.stream().noneMatch(Objects::nonNull)) {
                // A header-only table would make OpenPDF close a document with no pages.
                document.add(new Paragraph(NO_RECORDS));
            } else {
                document.add(buildTable(headers, rows, columnCount));
            }
        } catch (DocumentException e) {
            throw new IOException("Failed to generate PDF document", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] generatePdfBytes(final List<String> headers, final List<List<String>> rows) {
        return generatePdfBytes(null, headers, rows);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] generatePdfBytes(final ExportReportMeta meta, final List<String> headers,
                                   final List<List<String>> rows) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            writePdf(meta, headers, rows, baos);
        } catch (IOException e) {
            throw new UncheckedIOException("Error generating PDF bytes in memory", e);
        }
        return baos.toByteArray();
    }

    // The top of the first page: header with the logo, then title, description and the card of facts.
    private static void addCover(final Document document, final ExportReportMeta meta) throws DocumentException {
        document.add(buildPageHeader(meta));

        final Paragraph title = new Paragraph(meta.title(),
                FontFactory.getFont(FontFactory.HELVETICA_BOLD, TITLE_FONT_SIZE, TITLE_COLOR));
        title.setSpacingBefore(TITLE_SPACING_BEFORE);
        document.add(title);

        if (!meta.description().isBlank()) {
            final Paragraph description = new Paragraph(meta.description(),
                    FontFactory.getFont(FontFactory.HELVETICA, DESCRIPTION_FONT_SIZE, MUTED_TEXT_COLOR));
            description.setSpacingAfter(DESCRIPTION_SPACING_AFTER);
            document.add(description);
        }

        if (!meta.info().isEmpty()) {
            final PdfPTable card = buildInfoCard(meta.info());
            card.setSpacingAfter(INFO_SPACING_AFTER);
            document.add(card);
        }
    }

    private static PdfPTable buildPageHeader(final ExportReportMeta meta) {
        final PdfPTable header = new PdfPTable(2);
        header.setWidthPercentage(FULL_WIDTH);

        final PdfPCell left = new PdfPCell();
        left.setBorder(Rectangle.BOTTOM);
        left.setBorderColor(RULE_COLOR);
        left.setPaddingBottom(HEADER_PADDING);
        final Image logo = decodeLogo(meta.logoDataUrl());
        if (logo != null) {
            logo.scaleToFit(LOGO_MAX_WIDTH, LOGO_MAX_HEIGHT);
            left.addElement(logo);
        }
        header.addCell(left);

        final PdfPCell right = new PdfPCell(new Phrase(BRAND_WORD,
                FontFactory.getFont(FontFactory.HELVETICA, BRAND_FONT_SIZE, MUTED_TEXT_COLOR)));
        right.setBorder(Rectangle.BOTTOM);
        right.setBorderColor(RULE_COLOR);
        right.setPaddingBottom(HEADER_PADDING);
        right.setHorizontalAlignment(Element.ALIGN_RIGHT);
        right.setVerticalAlignment(Element.ALIGN_MIDDLE);
        header.addCell(right);
        return header;
    }

    // One cell per fact, label above value, all inside one tinted band.
    private static PdfPTable buildInfoCard(final List<ExportReportMeta.Item> info) {
        final PdfPTable card = new PdfPTable(info.size());
        card.setWidthPercentage(FULL_WIDTH);
        final Font labelFont = FontFactory.getFont(FontFactory.HELVETICA, INFO_LABEL_FONT_SIZE, MUTED_TEXT_COLOR);
        final Font valueFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, INFO_VALUE_FONT_SIZE, TITLE_COLOR);
        for (ExportReportMeta.Item item : info) {
            final Phrase text = new Phrase();
            text.add(new Chunk(item.label(), labelFont));
            text.add(Chunk.NEWLINE);
            text.add(new Chunk(item.value(), valueFont));
            final PdfPCell cell = new PdfPCell(text);
            cell.setBackgroundColor(HEADER_BACKGROUND);
            cell.setBorderColor(BORDER_COLOR);
            cell.setPadding(INFO_PADDING);
            card.addCell(cell);
        }
        return card;
    }

    // The logo of a report, or null when there is none or it is not an image OpenPDF can read (SVG, WebP).
    private static Image decodeLogo(final String dataUrl) {
        if (dataUrl == null) {
            return null;
        }
        final Matcher matcher = LOGO_DATA_URL.matcher(dataUrl);
        if (!matcher.matches()) {
            return null;
        }
        try {
            return Image.getInstance(Base64.getDecoder().decode(matcher.group(2)));
        } catch (IOException | RuntimeException unreadableLogo) {
            return null;
        }
    }

    private static PdfPTable buildTable(final List<String> headers, final List<List<String>> rows,
                                        final int columnCount) {
        final PdfPTable table = new PdfPTable(columnCount);
        table.setWidthPercentage(FULL_WIDTH);
        table.setSpacingBefore(TABLE_SPACING);
        addHeaderRow(table, headers);
        addDataRows(table, rows, columnCount);
        return table;
    }

    private static void addHeaderRow(final PdfPTable table, final List<String> headers) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        final Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, HEADER_FONT_SIZE, HEADER_TEXT_COLOR);
        for (String header : headers) {
            table.addCell(headerCell(header, headerFont));
        }
        table.setHeaderRows(1);
    }

    private static void addDataRows(final PdfPTable table, final List<List<String>> rows, final int columnCount) {
        if (rows == null) {
            return;
        }
        final Font dataFont = FontFactory.getFont(FontFactory.HELVETICA, DATA_FONT_SIZE, Color.BLACK);
        for (List<String> row : rows) {
            if (row != null) {
                addDataRow(table, row, columnCount, dataFont);
            }
        }
    }

    private static void addDataRow(final PdfPTable table, final List<String> row, final int columnCount,
                                   final Font dataFont) {
        for (int i = 0; i < columnCount; i++) {
            table.addCell(dataCell(i < row.size() ? row.get(i) : "", dataFont));
        }
    }

    private static PdfPCell headerCell(final String text, final Font font) {
        final PdfPCell cell = new PdfPCell(new Phrase(textOf(text), font));
        cell.setBackgroundColor(HEADER_BACKGROUND);
        cell.setBorderColor(BORDER_COLOR);
        cell.setPadding(HEADER_PADDING);
        return cell;
    }

    private static PdfPCell dataCell(final String text, final Font font) {
        final PdfPCell cell = new PdfPCell(new Phrase(textOf(text), font));
        cell.setBorderColor(BORDER_COLOR);
        cell.setPadding(DATA_PADDING);
        return cell;
    }

    private static String textOf(final String value) {
        return value != null ? value : "";
    }

    private static int resolveColumnCount(final List<String> headers, final List<List<String>> rows) {
        if (headers != null && !headers.isEmpty()) {
            return headers.size();
        }
        if (rows != null && !rows.isEmpty() && rows.get(0) != null) {
            return rows.get(0).size();
        }
        return 0;
    }

    /**
     * Draws the footer of every page: the report title at the left; the generation date and
     * "Pág. N de M" at the right. M is known only when the document closes, so it is written
     * into a template placed on every page.
     */
    private static final class FooterEvent extends PdfPageEventHelper {

        /** What the report says about itself: the footer uses its title and generation date. */
        private final ExportReportMeta meta;

        /** Holds the total number of pages, written when the document closes. */
        private PdfTemplate totalPages;

        /** Font of the footer text. */
        private BaseFont baseFont;

        FooterEvent(final ExportReportMeta meta) {
            this.meta = meta;
        }

        @Override
        public void onOpenDocument(final PdfWriter writer, final Document document) {
            try {
                baseFont = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            } catch (DocumentException | IOException e) {
                throw new ExceptionConverter(e);
            }
            totalPages = writer.getDirectContent().createTemplate(TOTAL_PAGES_WIDTH, TOTAL_PAGES_HEIGHT);
        }

        @Override
        public void onEndPage(final PdfWriter writer, final Document document) {
            final PdfContentByte canvas = writer.getDirectContent();
            canvas.saveState();
            canvas.setColorStroke(RULE_COLOR);
            canvas.moveTo(document.left(), FOOTER_RULE_Y);
            canvas.lineTo(document.right(), FOOTER_RULE_Y);
            canvas.stroke();
            canvas.setColorFill(MUTED_TEXT_COLOR);

            canvas.beginText();
            canvas.setFontAndSize(baseFont, FOOTER_FONT_SIZE);
            canvas.showTextAligned(Element.ALIGN_LEFT, meta.title(), document.left(), FOOTER_TEXT_Y, 0);
            final float totalX = document.right() - TOTAL_PAGES_WIDTH;
            final String generated = meta.generatedAt().isBlank() ? "" : "Generado el " + meta.generatedAt() + "   |   ";
            canvas.showTextAligned(Element.ALIGN_RIGHT, generated + "Pág. " + writer.getPageNumber() + " de",
                    totalX, FOOTER_TEXT_Y, 0);
            canvas.endText();
            canvas.addTemplate(totalPages, totalX + TOTAL_PAGES_GAP, FOOTER_TEXT_Y);
            canvas.restoreState();
        }

        @Override
        public void onCloseDocument(final PdfWriter writer, final Document document) {
            totalPages.beginText();
            totalPages.setFontAndSize(baseFont, FOOTER_FONT_SIZE);
            totalPages.setColorFill(MUTED_TEXT_COLOR);
            totalPages.setTextMatrix(0, 0);
            totalPages.showText(String.valueOf(writer.getPageNumber() - 1));
            totalPages.endText();
        }
    }
}
