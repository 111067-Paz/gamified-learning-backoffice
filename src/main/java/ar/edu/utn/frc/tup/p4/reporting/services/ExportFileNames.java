package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Builds the names of the exported files. A name never carries an identifier
 * and is safe to put in a download header.
 */
public final class ExportFileNames {

    /** Longest course fragment a file name may carry. */
    private static final int MAX_SLUG_LENGTH = 40;

    /** Name served when the stored one is missing. */
    private static final String DEFAULT_FILE_NAME = "export.csv";

    /** Accents and other marks left once a letter is decomposed. */
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    /** Any run of characters that are not ASCII letters or digits. */
    private static final Pattern NOT_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");

    /** A character a file name may not carry in a download header. */
    private static final Pattern UNSAFE_FOR_HEADER = Pattern.compile("[^A-Za-z0-9._-]");

    /** Constants and static helpers only: it must not be instantiated. */
    private ExportFileNames() {
    }

    /**
     * Turns a text into a short fragment of ASCII letters, digits and hyphens.
     *
     * @param text any text, such as a course name
     * @return the fragment, or an empty text when nothing usable is left
     */
    public static String slug(final String text) {
        if (text == null) {
            return "";
        }
        final String plain = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
        final String hyphenated = NOT_ALPHANUMERIC.matcher(plain.toLowerCase(Locale.ROOT)).replaceAll("-");
        final String trimmed = trimHyphens(hyphenated);
        final String cut = trimmed.length() > MAX_SLUG_LENGTH ? trimmed.substring(0, MAX_SLUG_LENGTH) : trimmed;
        return trimHyphens(cut);
    }

    /**
     * Builds the name of an exported file with format-specific extension.
     *
     * @param type export type
     * @param format export format (CSV, PDF, XLSX)
     * @param courseSlug fragment naming the course, or empty
     * @param timestamp generation moment, already formatted
     * @return the file name, ending with the format extension
     */
    public static String fileName(final ExportType type, final ExportFormat format,
                                  final String courseSlug, final String timestamp) {
        final String typePrefix = type != null ? type.name().toLowerCase(Locale.ROOT) : "report";
        final StringBuilder name = new StringBuilder("export_").append(typePrefix);
        if (courseSlug != null && !courseSlug.isEmpty()) {
            name.append('_').append(courseSlug);
        }
        final String extension = format != null ? format.name().toLowerCase(Locale.ROOT) : "csv";
        return name.append('_').append(timestamp).append('.').append(extension).toString();
    }

    /**
     * Builds the name of an exported file defaulting to CSV format.
     *
     * @param type export type
     * @param courseSlug fragment naming the course, or empty
     * @param timestamp generation moment, already formatted
     * @return the file name, ending in .csv
     */
    public static String fileName(final ExportType type, final String courseSlug, final String timestamp) {
        return fileName(type, ExportFormat.CSV, courseSlug, timestamp);
    }

    /**
     * Makes a stored file name safe to put in a Content-Disposition header.
     *
     * @param fileName stored file name
     * @return the name with every unsafe character replaced by an underscore
     */
    public static String safeForHeader(final String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return DEFAULT_FILE_NAME;
        }
        return UNSAFE_FOR_HEADER.matcher(fileName).replaceAll("_");
    }

    private static String trimHyphens(final String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '-') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '-') {
            end--;
        }
        return value.substring(start, end);
    }
}
