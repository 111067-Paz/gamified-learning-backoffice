package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterExportType;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportFileWriters;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.CsvFileWriter;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.CsvStreamGeneratorImpl;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.ExcelFileWriter;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.ExcelStreamGeneratorImpl;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.PdfFileWriter;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.PdfStreamGeneratorImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for ParameterExportServiceImpl")
class ParameterExportServiceImplTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-22T10:15:00Z"), ZoneOffset.UTC);
    private static final ExportFileWriters WRITERS = new ExportFileWriters(List.of(
            new CsvFileWriter(new CsvStreamGeneratorImpl()),
            new PdfFileWriter(new PdfStreamGeneratorImpl()),
            new ExcelFileWriter(new ExcelStreamGeneratorImpl())));
    private static final LocalDateTime UPDATED = LocalDateTime.of(2026, 10, 8, 9, 0);

    @Mock
    private GlobalParameterService parameterService;

    private ParameterExportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ParameterExportServiceImpl(parameterService, new ObjectMapper(), WRITERS, CLOCK);
    }

    private static ParameterResponseDto parameter(String key, String type, String name, Object value) {
        return ParameterResponseDto.builder()
                .key(key).name(name).description("Descripcion de " + key).value(value).version(1)
                .status("CONFIRMED").consumers(List.of("T09")).parameterType(type).updatedAt(UPDATED).build();
    }

    // Two system and three course parameters, one of them deprecated.
    private static List<ParameterResponseDto> catalog() {
        Map<String, Object> lives = new LinkedHashMap<>();
        lives.put("initial_lives", 3);
        lives.put("max_lives", 3);
        ParameterResponseDto deprecated = parameter("PAR-20", "COURSE", "Parametro viejo", 5);
        deprecated.setStatus("DEPRECATED");
        ParameterResponseDto courseLives = parameter("PAR-12", "COURSE", "Vidas iniciales", lives);
        courseLives.setVersion(2);
        return List.of(
                parameter("PAR-06", "SYSTEM", "Precio de una vida", 300),
                parameter("PAR-07", "SYSTEM", "Precio de equipamiento", 150),
                parameter("PAR-03", "COURSE", "Monedas por desafio", 100),
                courseLives,
                deprecated);
    }

    private static String textOf(ExportFormat format, byte[] content) throws IOException {
        return switch (format) {
            case CSV -> new String(content, StandardCharsets.UTF_8);
            case PDF -> pdfText(content);
            case XLSX -> xlsxText(content);
        };
    }

    private static String pdfText(byte[] content) throws IOException {
        PdfReader reader = new PdfReader(content);
        try {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            StringBuilder text = new StringBuilder();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                text.append(extractor.getTextFromPage(page)).append('\n');
            }
            return text.toString();
        } finally {
            reader.close();
        }
    }

    private static String xlsxText(byte[] content) throws IOException {
        StringBuilder text = new StringBuilder();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            workbook.getSheetAt(0).forEach(row -> row.forEach(cell -> text.append(cell).append('\t')));
        }
        return text.toString();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ExportFormat.class)
    @DisplayName("export returns the Content-Type, the extension and a non-empty file for each format")
    void export_eachFormat_returnsTheFileOfThatFormat(ExportFormat format) {
        // GIVEN
        when(parameterService.findAll()).thenReturn(catalog());

        // WHEN
        ExportDownloadDto download = service.export(ParameterExportType.SYSTEM, format);

        // THEN
        assertEquals(WRITERS.writerFor(format).contentType(), download.getContentType());
        assertEquals("export_parameters_system_20261022_101500." + WRITERS.writerFor(format).extension(),
                download.getFileName());
        assertTrue(download.getContent().length > 0);
    }

    @Test
    @DisplayName("The system tab holds only the SYSTEM parameters")
    void export_systemTab_listsOnlySystemParameters() throws IOException {
        // GIVEN
        when(parameterService.findAll()).thenReturn(catalog());

        // WHEN
        String csv = textOf(ExportFormat.CSV, service.export(ParameterExportType.SYSTEM, ExportFormat.CSV).getContent());

        // THEN
        assertTrue(csv.contains("PAR-06"));
        assertTrue(csv.contains("PAR-07"));
        assertFalse(csv.contains("PAR-03"));
        assertFalse(csv.contains("PAR-12"));
        assertFalse(csv.contains("PAR-20"));
    }

    @Test
    @DisplayName("The course tab holds only the COURSE parameters, deprecated ones included")
    void export_courseTab_listsOnlyCourseParametersWithTheirStatus() throws IOException {
        // GIVEN
        when(parameterService.findAll()).thenReturn(catalog());

        // WHEN
        ExportDownloadDto download = service.export(ParameterExportType.COURSE, ExportFormat.CSV);

        // THEN
        String csv = textOf(ExportFormat.CSV, download.getContent());
        assertEquals("export_parameters_course_20261022_101500.csv", download.getFileName());
        assertTrue(csv.contains("PAR-03,Monedas por desafio,Descripcion de PAR-03,100,1,Activo,T09,08/10/2026 09:00"));
        assertTrue(csv.contains("PAR-20,Parametro viejo,Descripcion de PAR-20,5,1,Inactivo,T09,08/10/2026 09:00"));
        assertFalse(csv.contains("PAR-06"));
        assertFalse(csv.contains("PAR-07"));
    }

    @Test
    @DisplayName("The CSV carries the headers and writes an object value as quoted JSON")
    void export_csv_carriesHeadersAndJsonValues() throws IOException {
        // GIVEN
        when(parameterService.findAll()).thenReturn(catalog());

        // WHEN
        String csv = textOf(ExportFormat.CSV, service.export(ParameterExportType.COURSE, ExportFormat.CSV).getContent());

        // THEN
        assertTrue(csv.contains("Clave,Nombre,Descripción,Valor,Versión,Estado,Consumidores,Actualizado"));
        assertTrue(csv.contains("PAR-12,Vidas iniciales,Descripcion de PAR-12,"
                + "\"{\"\"initial_lives\"\":3,\"\"max_lives\"\":3}\",2,Activo,T09,08/10/2026 09:00"));
    }

    @Test
    @DisplayName("A name a spreadsheet would run as a formula is neutralized in the CSV")
    void export_csv_neutralizesFormulaLikeText() throws IOException {
        // GIVEN
        when(parameterService.findAll()).thenReturn(List.of(
                parameter("PAR-06", "SYSTEM", "=HYPERLINK(1)", 300)));

        // WHEN
        String csv = textOf(ExportFormat.CSV, service.export(ParameterExportType.SYSTEM, ExportFormat.CSV).getContent());

        // THEN
        assertTrue(csv.contains("'=HYPERLINK(1)"));
    }

    @Test
    @DisplayName("The PDF carries the headers and the keys of the tab")
    void export_pdf_carriesHeadersAndKeys() throws IOException {
        // GIVEN
        when(parameterService.findAll()).thenReturn(catalog());

        // WHEN
        String pdf = textOf(ExportFormat.PDF, service.export(ParameterExportType.SYSTEM, ExportFormat.PDF).getContent());

        // THEN
        // Eight columns narrow the cells, so a text may wrap: compare it without line breaks.
        String flat = pdf.replaceAll("\\s+", "");
        assertTrue(flat.contains("Clave"));
        assertTrue(flat.contains("Consumidores"));
        assertTrue(flat.contains("PAR-06"));
        assertTrue(flat.contains("Preciodeunavida"));
        assertFalse(flat.contains("PAR-12"));
    }

    @Test
    @DisplayName("The workbook has eight columns, the version as a number and the rest as text")
    void export_xlsx_hasEightColumnsAndNumericVersion() throws IOException {
        // GIVEN
        when(parameterService.findAll()).thenReturn(catalog());

        // WHEN
        byte[] xlsx = service.export(ParameterExportType.SYSTEM, ExportFormat.XLSX).getContent();

        // THEN
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertEquals(8, sheet.getRow(0).getLastCellNum());
            assertEquals(3, sheet.getPhysicalNumberOfRows());
            assertEquals("PAR-06", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals(CellType.STRING, sheet.getRow(1).getCell(3).getCellType());
            assertEquals(CellType.NUMERIC, sheet.getRow(1).getCell(4).getCellType());
            assertEquals(1.0, sheet.getRow(1).getCell(4).getNumericCellValue());
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ExportFormat.class)
    @DisplayName("A tab with no parameters still downloads a valid file with its headers")
    void export_tabWithoutParameters_downloadsAFileWithoutRows(ExportFormat format) throws IOException {
        // GIVEN
        when(parameterService.findAll()).thenReturn(List.of(parameter("PAR-03", "COURSE", "Monedas", 100)));

        // WHEN
        ExportDownloadDto download = service.export(ParameterExportType.SYSTEM, format);

        // THEN
        assertTrue(download.getContent().length > 0);
        String text = textOf(format, download.getContent());
        assertFalse(text.contains("PAR-03"), format + " leaks a parameter of the other tab");
        if (format == ExportFormat.CSV || format == ExportFormat.XLSX) {
            assertTrue(text.contains("Clave"), format + " lost the headers");
        }
    }

    @Test
    @DisplayName("export refuses a missing tab before reading the catalog")
    void export_nullType_throwsIllegalArgument() {
        // GIVEN / WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> service.export(null, ExportFormat.CSV));
        verifyNoInteractions(parameterService);
    }

    @Test
    @DisplayName("export refuses a missing format before reading the catalog")
    void export_nullFormat_throwsIllegalArgument() {
        // GIVEN / WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> service.export(ParameterExportType.SYSTEM, null));
        verifyNoInteractions(parameterService);
    }

    @Test
    @DisplayName("A failure reading the catalog reaches the caller and no file is built")
    void export_catalogFails_propagatesTheFailure() {
        // GIVEN
        when(parameterService.findAll()).thenThrow(new IllegalStateException("catalog unavailable"));

        // WHEN / THEN
        assertThrows(IllegalStateException.class, () -> service.export(ParameterExportType.SYSTEM, ExportFormat.PDF));
    }
}
