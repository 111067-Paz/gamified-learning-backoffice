package ar.edu.utn.frc.tup.p4.reporting.services;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/**
 * Generates Portable Document Format (PDF) files from tabular datasets.
 */
public interface PdfStreamGenerator {

    /**
     * Writes headers and tabular rows into the given output stream as a PDF document.
     *
     * @param headers column headers
     * @param rows row cells
     * @param outputStream target output stream
     * @throws IOException when writing to the stream fails
     */
    void writePdf(List<String> headers, List<List<String>> rows, OutputStream outputStream) throws IOException;

    /**
     * Generates a complete PDF document in memory and returns its bytes.
     *
     * @param headers column headers
     * @param rows row cells
     * @return PDF binary content
     */
    byte[] generatePdfBytes(List<String> headers, List<List<String>> rows);
}
