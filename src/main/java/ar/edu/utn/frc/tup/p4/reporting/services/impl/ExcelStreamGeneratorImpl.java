package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.ExcelStreamGenerator;
import lombok.NoArgsConstructor;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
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
import java.math.BigDecimal;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * {@link ExcelStreamGenerator} backed by the Apache POI SXSSF streaming API.
 * A cell is a string cell, which Excel never evaluates as a formula, so a text
 * like {@code =1+1} needs no sanitizing here (CSV does). Only a plain number in
 * a numeric column becomes a numeric cell, and an empty one a blank cell.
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

    /** Plain decimal: optional minus, no leading zeros, dot separator. */
    private static final Pattern PLAIN_NUMBER = Pattern.compile("-?(0|[1-9]\\d*)(\\.\\d+)?");

    /** Digits a double keeps exactly; a longer number stays text. */
    private static final int MAX_EXACT_DIGITS = 15;

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeExcel(final List<String> headers,
                           final List<List<String>> rows,
                           final OutputStream outputStream) throws IOException {
        writeExcel(headers, rows, Set.of(), outputStream);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void writeExcel(final List<String> headers,
                           final List<List<String>> rows,
                           final Set<Integer> numericColumns,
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
                addDataRows(sheet, rows, columnCount, firstDataRow,
                        numericColumns == null ? Set.of() : numericColumns);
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
        return generateExcelBytes(headers, rows, Set.of());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] generateExcelBytes(final List<String> headers, final List<List<String>> rows,
                                     final Set<Integer> numericColumns) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            writeExcel(headers, rows, numericColumns, baos);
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
                                    final int columnCount, final int firstRow,
                                    final Set<Integer> numericColumns) {
        if (rows == null) {
            return;
        }
        int rowIdx = firstRow;
        for (List<String> row : rows) {
            if (row != null) {
                addDataRow(sheet.createRow(rowIdx++), row, columnCount, numericColumns);
            }
        }
    }

    private static void addDataRow(final SXSSFRow dataRow, final List<String> row, final int columnCount,
                                   final Set<Integer> numericColumns) {
        for (int i = 0; i < columnCount; i++) {
            final String value = i < row.size() ? row.get(i) : null;
            final boolean numeric = numericColumns.contains(i);
            if (numeric && (value == null || value.isEmpty())) {
                // A hidden value is a blank cell, not "" text: charts and
                // ISBLANK see it as empty, never as 0.
                dataRow.createCell(i, CellType.BLANK);
            } else {
                writeCell(dataRow.createCell(i), value, numeric);
            }
        }
    }

    private static void writeCell(final SXSSFCell cell, final String value, final boolean numeric) {
        final OptionalDouble number = numeric ? numberOf(value) : OptionalDouble.empty();
        if (number.isPresent()) {
            cell.setCellValue(number.getAsDouble());
        } else {
            cell.setCellValue(textOf(value));
        }
    }

    // Only a plain number becomes a numeric cell: "=1+1", "-2+3", "007" or an
    // empty cell stay text, and so does a number a double would round.
    private static OptionalDouble numberOf(final String value) {
        if (value == null || !PLAIN_NUMBER.matcher(value).matches()) {
            return OptionalDouble.empty();
        }
        final BigDecimal number = new BigDecimal(value);
        if (number.precision() > MAX_EXACT_DIGITS) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(number.doubleValue());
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
