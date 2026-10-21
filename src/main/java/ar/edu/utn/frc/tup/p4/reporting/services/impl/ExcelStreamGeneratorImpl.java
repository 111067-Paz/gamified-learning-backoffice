package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.ExcelStreamGenerator;
import lombok.NoArgsConstructor;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.xssf.streaming.SXSSFCell;
import org.apache.poi.xssf.streaming.SXSSFRow;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * {@link ExcelStreamGenerator} backed by the Apache POI SXSSF streaming API.
 * Every cell is a string cell: Excel never evaluates it as a formula,
 * so a text like {@code =1+1} needs no sanitizing here (CSV does).
 */
@Service
@NoArgsConstructor
public class ExcelStreamGeneratorImpl implements ExcelStreamGenerator {

    /** Default sheet name for the export. */
    private static final String DEFAULT_SHEET_NAME = "Report";

    /** Number of rows kept in memory window before flushing to disk. */
    private static final int ROW_ACCESS_WINDOW_SIZE = 100;

    /** Default column width in 1/256th of a character width (20 characters). */
    private static final int DEFAULT_COLUMN_WIDTH = 20 * 256;

    /** Longest text an Excel cell accepts. */
    private static final int MAX_CELL_LENGTH = 32767;

    /** Tail of a text that was cut to fit a cell. */
    private static final String TRUNCATION_MARKER = "...";

    /** Font size of the header row, in points. */
    private static final short HEADER_FONT_POINTS = 10;

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeExcel(final List<String> headers,
                           final List<List<String>> rows,
                           final OutputStream outputStream) throws IOException {
        if (outputStream == null) {
            throw new IllegalArgumentException("OutputStream must not be null");
        }
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(ROW_ACCESS_WINDOW_SIZE)) {
            try {
                final SXSSFSheet sheet = workbook.createSheet(DEFAULT_SHEET_NAME);
                final int columnCount = resolveColumnCount(headers, rows);
                for (int c = 0; c < columnCount; c++) {
                    sheet.setColumnWidth(c, DEFAULT_COLUMN_WIDTH);
                }
                final int firstDataRow = addHeaderRow(sheet, headers, createHeaderStyle(workbook));
                addDataRows(sheet, rows, columnCount, firstDataRow);
                workbook.write(outputStream);
            } finally {
                // Deletes the temporary files SXSSF spills its rows to.
                workbook.dispose();
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] generateExcelBytes(final List<String> headers, final List<List<String>> rows) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            writeExcel(headers, rows, baos);
        } catch (IOException e) {
            throw new UncheckedIOException("Error generating Excel XLSX bytes in memory", e);
        }
        return baos.toByteArray();
    }

    private static int addHeaderRow(final SXSSFSheet sheet, final List<String> headers, final CellStyle style) {
        if (headers == null || headers.isEmpty()) {
            return 0;
        }
        final SXSSFRow headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.size(); i++) {
            final SXSSFCell cell = headerRow.createCell(i);
            cell.setCellValue(textOf(headers.get(i)));
            cell.setCellStyle(style);
        }
        return 1;
    }

    private static void addDataRows(final SXSSFSheet sheet, final List<List<String>> rows,
                                    final int columnCount, final int firstRow) {
        if (rows == null) {
            return;
        }
        int rowIdx = firstRow;
        for (List<String> row : rows) {
            if (row != null) {
                addDataRow(sheet.createRow(rowIdx++), row, columnCount);
            }
        }
    }

    private static void addDataRow(final SXSSFRow dataRow, final List<String> row, final int columnCount) {
        for (int i = 0; i < columnCount; i++) {
            dataRow.createCell(i).setCellValue(i < row.size() ? textOf(row.get(i)) : "");
        }
    }

    // Excel rejects cells over 32767 chars; a longer text is cut and marked.
    private static String textOf(final String value) {
        if (value == null) {
            return "";
        }
        if (value.length() <= MAX_CELL_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_CELL_LENGTH - TRUNCATION_MARKER.length()) + TRUNCATION_MARKER;
    }

    private static CellStyle createHeaderStyle(final SXSSFWorkbook workbook) {
        final CellStyle style = workbook.createCellStyle();
        final Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints(HEADER_FONT_POINTS);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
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
}
