package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
        String headerPrefix = new String(result, 0, Math.min(result.length, 5));
        assertTrue(headerPrefix.startsWith("%PDF"));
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
