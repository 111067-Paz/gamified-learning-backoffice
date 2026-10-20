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
import java.util.regex.Pattern;

/**
 * Implementation of {@link ExcelStreamGenerator} using Apache POI SXSSF streaming workbook
 * with formula injection (CWE-1236) mitigations.
 */
@Service
@NoArgsConstructor
public class ExcelStreamGeneratorImpl implements ExcelStreamGenerator {

    /** Default sheet name for the export. */
    private static final String DEFAULT_SHEET_NAME = "Report";

    /** Number of rows kept in memory window before flushing to disk. */
    private static final int ROW_ACCESS_WINDOW_SIZE = 100;

    /** Characters that trigger formula execution in spreadsheets. */
    private static final String FORMULA_TRIGGERS = "=+-@＝＋－＠";

    /** Formula sanitization prefix. */
    private static final String FORMULA_PREFIX = "'";

    /** Pattern matching plain numeric strings. */
    private static final Pattern PLAIN_NUMBER = Pattern.compile("-?\\d+([.,]\\d+)?");

    /** Tab character. */
    private static final char TAB = '\t';

    /** Carriage return character. */
    private static final char CARRIAGE_RETURN = '\r';

    /** Default column width in 1/256th of a character width (20 characters). */
    private static final int DEFAULT_COLUMN_WIDTH = 20 * 256;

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

        final SXSSFWorkbook workbook = new SXSSFWorkbook(ROW_ACCESS_WINDOW_SIZE);
        try {
            final SXSSFSheet sheet = workbook.createSheet(DEFAULT_SHEET_NAME);
            final CellStyle headerStyle = createHeaderStyle(workbook);
            final int columnCount = resolveColumnCount(headers, rows);

            for (int c = 0; c < columnCount; c++) {
                sheet.setColumnWidth(c, DEFAULT_COLUMN_WIDTH);
            }

            int rowIdx = 0;
            if (headers != null && !headers.isEmpty()) {
                final SXSSFRow headerRow = sheet.createRow(rowIdx++);
                for (int i = 0; i < headers.size(); i++) {
                    final SXSSFCell cell = headerRow.createCell(i);
                    cell.setCellValue(headers.get(i) != null ? headers.get(i) : "");
                    cell.setCellStyle(headerStyle);
                }
            }

            if (rows != null) {
                for (List<String> row : rows) {
                    if (row == null) {
                        continue;
                    }
                    final SXSSFRow dataRow = sheet.createRow(rowIdx++);
                    for (int i = 0; i < columnCount; i++) {
                        final String value = i < row.size() ? row.get(i) : "";
                        final SXSSFCell cell = dataRow.createCell(i);
                        cell.setCellValue(escapeFormula(value));
                    }
                }
            }

            workbook.write(outputStream);
        } finally {
            workbook.dispose();
            workbook.close();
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

    private CellStyle createHeaderStyle(final SXSSFWorkbook workbook) {
        final CellStyle style = workbook.createCellStyle();
        final Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 10);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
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

    private String escapeFormula(final String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        if (isFormulaTrigger(value)) {
            return FORMULA_PREFIX + value;
        }
        return value;
    }

    private boolean isFormulaTrigger(final String value) {
        if (value.isEmpty()) {
            return false;
        }
        final char first = value.charAt(0);
        if (first == TAB || first == CARRIAGE_RETURN) {
            return true;
        }
        int start = 0;
        while (start < value.length() && Character.isWhitespace(value.charAt(start))) {
            start++;
        }
        return start < value.length()
                && FORMULA_TRIGGERS.indexOf(value.charAt(start)) >= 0
                && !PLAIN_NUMBER.matcher(value.substring(start).strip()).matches();
    }
}
