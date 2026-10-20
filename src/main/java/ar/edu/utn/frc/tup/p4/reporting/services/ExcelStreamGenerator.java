package ar.edu.utn.frc.tup.p4.reporting.services;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/**
 * Generates Microsoft Excel (XLSX) spreadsheets from tabular datasets using streaming.
 */
public interface ExcelStreamGenerator {

    /**
     * Writes headers and tabular rows into the given output stream as an Excel XLSX workbook.
     *
     * @param headers column headers
     * @param rows row cells
     * @param outputStream target output stream
     * @throws IOException when writing to the stream fails
     */
    void writeExcel(List<String> headers, List<List<String>> rows, OutputStream outputStream) throws IOException;

    /**
     * Generates a complete Excel XLSX workbook in memory and returns its bytes.
     *
     * @param headers column headers
     * @param rows row cells
     * @return Excel XLSX binary content
     */
    byte[] generateExcelBytes(List<String> headers, List<List<String>> rows);
}
