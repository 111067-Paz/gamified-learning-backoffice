package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.PdfStreamGenerator;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * Implementation of {@link PdfStreamGenerator} using OpenPDF.
 */
@Service
@NoArgsConstructor
public class PdfStreamGeneratorImpl implements PdfStreamGenerator {

    /** Font size for report table headers. */
    private static final float HEADER_FONT_SIZE = 9f;

    /** Font size for report table data cells. */
    private static final float DATA_FONT_SIZE = 8f;

    /** Background color for table headers. */
    private static final Color HEADER_BACKGROUND = new Color(240, 244, 248);

    /** Header cell text color. */
    private static final Color HEADER_TEXT_COLOR = new Color(30, 41, 59);

    /** Table border color. */
    private static final Color BORDER_COLOR = new Color(203, 213, 225);

    /**
     * {@inheritDoc}
     */
    @Override
    public void writePdf(final List<String> headers,
                         final List<List<String>> rows,
                         final OutputStream outputStream) throws IOException {
        if (outputStream == null) {
            throw new IllegalArgumentException("OutputStream must not be null");
        }

        final Document document = new Document(PageSize.A4.rotate(), 20, 20, 20, 20);
        try {
            PdfWriter.getInstance(document, outputStream);
            document.open();

            final int columnCount = resolveColumnCount(headers, rows);
            if (columnCount == 0) {
                document.add(new Paragraph("No records found to display."));
                return;
            }

            final PdfPTable table = new PdfPTable(columnCount);
            table.setWidthPercentage(100f);
            table.setSpacingBefore(10f);

            final Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, HEADER_FONT_SIZE, HEADER_TEXT_COLOR);
            final Font dataFont = FontFactory.getFont(FontFactory.HELVETICA, DATA_FONT_SIZE, Color.BLACK);

            if (headers != null && !headers.isEmpty()) {
                for (String header : headers) {
                    final PdfPCell cell = new PdfPCell(new Phrase(header != null ? header : "", headerFont));
                    cell.setBackgroundColor(HEADER_BACKGROUND);
                    cell.setBorderColor(BORDER_COLOR);
                    cell.setPadding(6f);
                    table.addCell(cell);
                }
                table.setHeaderRows(1);
            }

            if (rows != null) {
                for (List<String> row : rows) {
                    if (row == null) {
                        continue;
                    }
                    for (int i = 0; i < columnCount; i++) {
                        final String value = i < row.size() ? row.get(i) : "";
                        final PdfPCell cell = new PdfPCell(new Phrase(value != null ? value : "", dataFont));
                        cell.setBorderColor(BORDER_COLOR);
                        cell.setPadding(5f);
                        table.addCell(cell);
                    }
                }
            }

            document.add(table);
        } catch (DocumentException e) {
            throw new IOException("Failed to generate PDF document", e);
        } finally {
            if (document.isOpen()) {
                document.close();
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] generatePdfBytes(final List<String> headers, final List<List<String>> rows) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            writePdf(headers, rows, baos);
        } catch (IOException e) {
            throw new UncheckedIOException("Error generating PDF bytes in memory", e);
        }
        return baos.toByteArray();
    }

    private int resolveColumnCount(final List<String> headers, final List<List<String>> rows) {
        if (headers != null && !headers.isEmpty()) {
            return headers.size();
        }
        if (rows != null && !rows.isEmpty() && rows.get(0) != null) {
            return rows.get(0).size();
        }
        return 0;
    }
}
