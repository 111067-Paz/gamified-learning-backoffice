package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("Unit tests for PdfStreamGeneratorImpl")
class PdfStreamGeneratorImplTest {

    private PdfStreamGeneratorImpl generator;

    @BeforeEach
    void setUp() {
        generator = new PdfStreamGeneratorImpl();
    }

    @Test
    @DisplayName("generatePdfBytes produces valid PDF byte array starting with %PDF- header")
    void generatePdfBytes_withValidHeadersAndRows_returnsPdfBytes() {
        // GIVEN
        List<String> headers = List.of("Col1", "Col2");
        List<List<String>> rows = List.of(List.of("Val1", "Val2"));

        // WHEN
        byte[] result = generator.generatePdfBytes(headers, rows);

        // THEN
        assertNotNull(result);
        assertTrue(result.length > 0);
        String headerPrefix = new String(result, 0, Math.min(result.length, 5), StandardCharsets.ISO_8859_1);
        assertTrue(headerPrefix.startsWith("%PDF"));
    }

    @Test
    @DisplayName("generatePdfBytes writes the headers and the data cells as readable text")
    void generatePdfBytes_withHeadersAndRows_containsHeaderAndCellText() throws IOException {
        // GIVEN
        List<String> headers = List.of("Alumno", "Nivel de riesgo");
        List<List<String>> rows = List.of(List.of("Ana Pérez", "Riesgo alto"));

        // WHEN
        String text = extractText(generator.generatePdfBytes(headers, rows));

        // THEN
        assertTrue(text.contains("Nivel de riesgo"), "header missing in: " + text);
        assertTrue(text.contains("Ana Pérez"), "Latin-1 data cell missing in: " + text);
        assertTrue(text.contains("Riesgo alto"), "data cell missing in: " + text);
    }

    @Test
    @DisplayName("generatePdfBytes without columns writes the empty-report notice")
    void generatePdfBytes_withoutColumns_writesNotice() throws IOException {
        // GIVEN / WHEN
        String text = extractText(generator.generatePdfBytes(List.of(), List.of()));

        // THEN
        assertTrue(text.contains("No hay registros para mostrar."), "notice missing in: " + text);
    }

    @Test
    @DisplayName("generatePdfBytes with headers and no rows writes the notice, not a header-only table")
    void generatePdfBytes_withHeadersAndNoRows_writesNotice() throws IOException {
        // GIVEN / WHEN
        byte[] pdf = generator.generatePdfBytes(List.of("Clave", "Valor"), List.of());

        // THEN
        assertTrue(new String(pdf, 0, 4, StandardCharsets.ISO_8859_1).startsWith("%PDF"));
        assertTrue(extractText(pdf).contains("No hay registros para mostrar."));
    }

    @Test
    @DisplayName("generatePdfBytes with headers and null rows writes the notice")
    void generatePdfBytes_withHeadersAndNullRows_writesNotice() throws IOException {
        // GIVEN / WHEN
        byte[] pdf = generator.generatePdfBytes(List.of("Clave", "Valor"), null);

        // THEN
        assertTrue(new String(pdf, 0, 4, StandardCharsets.ISO_8859_1).startsWith("%PDF"));
        assertTrue(extractText(pdf).contains("No hay registros para mostrar."));
    }

    private static String extractText(final byte[] pdf) throws IOException {
        PdfReader reader = new PdfReader(pdf);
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

    @Test
    @DisplayName("generatePdfBytes handles empty or null data without failure")
    void generatePdfBytes_withEmptyData_returnsValidPdf() {
        // GIVEN
        List<String> headers = List.of();
        List<List<String>> rows = List.of();

        // WHEN
        byte[] result = generator.generatePdfBytes(headers, rows);

        // THEN
        assertNotNull(result);
        assertTrue(result.length > 0);
    }

    @Test
    @DisplayName("writePdf throws IllegalArgumentException when outputStream is null")
    void writePdf_withNullStream_throwsIllegalArgumentException() {
        // GIVEN
        List<String> headers = List.of("H1");
        List<List<String>> rows = List.of(List.of("D1"));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> generator.writePdf(headers, rows, null));
    }

    @Test
    @DisplayName("writePdf successfully writes into output stream")
    void writePdf_withValidStream_writesData() throws IOException {
        // GIVEN
        List<String> headers = List.of("H1", "H2");
        List<List<String>> rows = List.of(List.of("A", "B"), List.of("C", "D"));
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        // WHEN
        generator.writePdf(headers, rows, baos);

        // THEN
        byte[] written = baos.toByteArray();
        assertTrue(written.length > 0);
    }
}
