package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("Unit tests for ExcelStreamGeneratorImpl")
class ExcelStreamGeneratorImplTest {

    private ExcelStreamGeneratorImpl generator;

    @BeforeEach
    void setUp() {
        generator = new ExcelStreamGeneratorImpl();
    }

    @Test
    @DisplayName("generateExcelBytes produces readable XLSX workbook with headers and data")
    void generateExcelBytes_withValidData_producesReadableWorkbook() throws IOException {
        // GIVEN
        List<String> headers = List.of("ColA", "ColB");
        List<List<String>> rows = List.of(List.of("ValueA1", "ValueB1"));

        // WHEN
        byte[] bytes = generator.generateExcelBytes(headers, rows);

        // THEN
        assertNotNull(bytes);
        assertTrue(bytes.length > 0);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertNotNull(sheet);
            XSSFRow headerRow = sheet.getRow(0);
            assertEquals("ColA", headerRow.getCell(0).getStringCellValue());
            assertEquals("ColB", headerRow.getCell(1).getStringCellValue());

            XSSFRow dataRow = sheet.getRow(1);
            assertEquals("ValueA1", dataRow.getCell(0).getStringCellValue());
            assertEquals("ValueB1", dataRow.getCell(1).getStringCellValue());
        }
    }

    @Test
    @DisplayName("generateExcelBytes preserves string values without formula evaluation")
    void generateExcelBytes_withFormulaTrigger_storesAsStringCell() throws IOException {
        // GIVEN
        List<String> headers = List.of("FormulaCol");
        List<List<String>> rows = List.of(
                List.of("=1+1"),
                List.of("@SUM(A1:A5)"),
                List.of("+100"),
                List.of("-42")
        );

        // WHEN
        byte[] bytes = generator.generateExcelBytes(headers, rows);

        // THEN
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertEquals("=1+1", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("@SUM(A1:A5)", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals("+100", sheet.getRow(3).getCell(0).getStringCellValue());
            assertEquals("-42", sheet.getRow(4).getCell(0).getStringCellValue());
        }
    }

    @Test
    @DisplayName("generateExcelBytes keeps a formula-looking text as a plain string cell, unchanged")
    void generateExcelBytes_withFormulaLookingText_keepsItAsPlainText() throws IOException {
        // GIVEN
        List<String> texts = List.of("=1+1", "@SUM(A1)", "+cmd", "-2+3");

        // WHEN
        byte[] bytes = generator.generateExcelBytes(List.of("Col"), texts.stream().map(List::of).toList());

        // THEN
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for (int i = 0; i < texts.size(); i++) {
                Cell cell = workbook.getSheetAt(0).getRow(i + 1).getCell(0);
                assertEquals(CellType.STRING, cell.getCellType());
                assertEquals(texts.get(i), cell.getStringCellValue());
            }
        }
    }

    @Test
    @DisplayName("generateExcelBytes cuts a cell longer than the Excel limit instead of failing")
    void generateExcelBytes_withOversizedCell_truncatesIt() throws IOException {
        // GIVEN
        String huge = "x".repeat(40_000);

        // WHEN
        byte[] bytes = generator.generateExcelBytes(List.of("Col"), List.of(List.of(huge)));

        // THEN
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            String cell = workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue();
            assertEquals(32_767, cell.length());
            assertTrue(cell.endsWith("..."));
        }
    }

    @Test
    @DisplayName("writeExcel throws IllegalArgumentException when outputStream is null")
    void writeExcel_withNullStream_throwsIllegalArgumentException() {
        // GIVEN
        List<String> headers = List.of("H1");
        List<List<String>> rows = List.of(List.of("D1"));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> generator.writeExcel(headers, rows, null));
    }

    @Test
    @DisplayName("writeExcel handles empty headers and rows gracefully")
    void writeExcel_withEmptyData_writesEmptySheet() throws IOException {
        // GIVEN
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        // WHEN
        generator.writeExcel(List.of(), List.of(), baos);

        // THEN
        byte[] bytes = baos.toByteArray();
        assertTrue(bytes.length > 0);
    }
}
