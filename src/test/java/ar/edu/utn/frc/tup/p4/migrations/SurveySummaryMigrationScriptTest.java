package ar.edu.utn.frc.tup.p4.migrations;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads the V22 script as text, so the anonymity rules of the survey summary
 * (RF-ENC-04, RF-ENC-12) are checked on every run, with or without Docker.
 * The real PostgreSQL behavior is covered in SurveySummaryMigrationIntegrationTest.
 */
class SurveySummaryMigrationScriptTest {

    /** Location of the migration on the classpath. */
    private static final String SCRIPT = "db/migration/V22__reporting_survey_summary.sql";

    /** Counts the table keeps; each one must reject a negative value. */
    private static final List<String> COUNT_COLUMNS = List.of(
            "one_star", "two_stars", "three_stars", "four_stars", "five_stars", "abstentions");

    /** Script in lower case, without comments and with single spaces. */
    private static String sql;

    /**
     * Loads the script and normalizes it, dropping the comments: they may
     * name the very things the table must not hold.
     *
     * @throws IOException if the script cannot be read
     */
    @BeforeAll
    static void loadScript() throws IOException {
        try (InputStream in = SurveySummaryMigrationScriptTest.class.getClassLoader()
                .getResourceAsStream(SCRIPT)) {
            assertNotNull(in, "Missing migration " + SCRIPT);
            String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            sql = raw.replaceAll("--[^\\r\\n]*", " ")
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("\\s+", " ");
        }
    }

    @Test
    @DisplayName("V22 creates reporting.survey_summary")
    void script_v22_createsTheSurveySummaryTable() {
        // GIVEN: the normalized V22 script
        Pattern createTable = Pattern.compile("create table (if not exists )?reporting\\.survey_summary");

        // WHEN
        boolean createsTable = createTable.matcher(sql).find();

        // THEN
        assertTrue(createsTable, "V22 must create reporting.survey_summary");
    }

    @Test
    @DisplayName("V22 declares the course, the dimension, the five star counts, the abstentions and the closed flag")
    void script_v22_declaresEveryColumn() {
        // GIVEN
        List<String> columns = List.of("course_id", "dimension", "one_star", "two_stars", "three_stars",
                "four_stars", "five_stars", "abstentions", "survey_closed");

        // WHEN
        List<String> missing = columns.stream()
                .filter(column -> !sql.contains(" " + column + " "))
                .toList();

        // THEN
        assertTrue(missing.isEmpty(), "Missing columns " + missing);
    }

    @Test
    @DisplayName("V22 stores no date or time of any kind, so two readings cannot rebuild when an answer arrived")
    void script_v22_declaresNoTemporalColumn() {
        // GIVEN
        List<String> temporalTypes = List.of("timestamp", "timestamptz", "date", "time", "interval", "now()");

        // WHEN
        List<String> used = temporalTypes.stream()
                .filter(type -> Pattern.compile("(^|[^a-z_])" + Pattern.quote(type) + "([^a-z_]|$)")
                        .matcher(sql).find())
                .toList();

        // THEN
        assertTrue(used.isEmpty(), "V22 must not use " + used);
    }

    @Test
    @DisplayName("V22 stores no author, student or teacher")
    void script_v22_declaresNoIdentifyingColumn() {
        // GIVEN
        List<String> identifying = List.of("author", "student", "respondent", "user", "teacher", "professor");

        // WHEN
        List<String> mentioned = identifying.stream()
                .filter(sql::contains)
                .toList();

        // THEN
        assertTrue(mentioned.isEmpty(), "V22 must not mention " + mentioned);
    }

    @Test
    @DisplayName("The key is the course and the dimension")
    void script_v22_keysByCourseAndDimension() {
        // GIVEN: the normalized V22 script
        String expectedKey = "primary key (course_id, dimension)";

        // WHEN
        boolean declaresKey = sql.contains(expectedKey);

        // THEN
        assertTrue(declaresKey, "V22 must key the table by (course_id, dimension)");
    }

    @Test
    @DisplayName("Every count rejects a negative value")
    void script_v22_rejectsNegativeCounts() {
        // GIVEN: the columns that hold a count
        // WHEN
        List<String> unchecked = COUNT_COLUMNS.stream()
                .filter(column -> !sql.contains("check (" + column + " >= 0)"))
                .toList();

        // THEN
        assertTrue(unchecked.isEmpty(), "Missing non-negative check on " + unchecked);
    }

    @Test
    @DisplayName("The dimension is course or content")
    void script_v22_limitsTheDimension() {
        // GIVEN: the normalized V22 script
        String expectedCheck = "dimension in ('course', 'content')";

        // WHEN
        boolean limitsDimension = sql.contains(expectedCheck);

        // THEN
        assertTrue(limitsDimension, "V22 must restrict the dimension to COURSE and CONTENT");
    }

    @Test
    @DisplayName("No course may be called ALL, the marker of the platform scope used by the RLS of V20")
    void script_v22_rejectsThePlatformScopeMarker() {
        // GIVEN: the normalized V22 script
        String expectedCheck = "check (course_id <> 'all')";

        // WHEN
        boolean rejectsMarker = sql.contains(expectedCheck);

        // THEN
        assertTrue(rejectsMarker, "V22 must reject the course id 'ALL'");
    }
}
