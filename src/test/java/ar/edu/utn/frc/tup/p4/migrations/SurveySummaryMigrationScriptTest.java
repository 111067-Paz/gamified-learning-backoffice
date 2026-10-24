package ar.edu.utn.frc.tup.p4.migrations;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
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
 * Reads the V22 and V151 scripts as text, so the anonymity rules of the survey summary
 * (RF-ENC-04, RF-ENC-12) are checked on every run, with or without Docker.
 * The real PostgreSQL behavior is covered in SurveySummaryMigrationIntegrationTest.
 */
@Tag("unit")
@Tag("migrations")
class SurveySummaryMigrationScriptTest {

    /** Location of the V22 migration on the classpath. */
    private static final String SCRIPT_V22 = "db/migration/V22__reporting_survey_summary.sql";

    /** Location of the V151 migration on the classpath. */
    private static final String SCRIPT_V151 = "db/migration/V151__reporting_survey_nps_and_participation.sql";

    /** Counts the table keeps; each one must reject a negative value. */
    private static final List<String> COUNT_COLUMNS = List.of(
            "one_star", "two_stars", "three_stars", "four_stars", "five_stars", "abstentions");

    /** NPS score columns in V151; each one must reject a negative value. */
    private static final List<String> NPS_SCORE_COLUMNS = List.of(
            "score_1", "score_2", "score_3", "score_4", "score_5",
            "score_6", "score_7", "score_8", "score_9", "score_10");

    /** Script V22 in lower case, without comments and with single spaces. */
    private static String sqlV22;

    /** Script V151 in lower case, without comments and with single spaces. */
    private static String sqlV151;

    /**
     * Loads the scripts and normalizes them, dropping comments.
     *
     * @throws IOException if any script cannot be read
     */
    @BeforeAll
    static void loadScripts() throws IOException {
        sqlV22 = readNormalizedScript(SCRIPT_V22);
        sqlV151 = readNormalizedScript(SCRIPT_V151);
    }

    private static String readNormalizedScript(String resourcePath) throws IOException {
        try (InputStream in = SurveySummaryMigrationScriptTest.class.getClassLoader()
                .getResourceAsStream(resourcePath)) {
            assertNotNull(in, "Missing migration " + resourcePath);
            String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return raw.replaceAll("--[^\\r\\n]*", " ")
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("\\s+", " ");
        }
    }

    @Test
    @Tag("migrations")
    @DisplayName("V22 creates reporting.survey_summary")
    void script_v22_createsTheSurveySummaryTable() {
        // GIVEN: the normalized V22 script
        Pattern createTable = Pattern.compile("create table (if not exists )?reporting\\.survey_summary");

        // WHEN
        boolean createsTable = createTable.matcher(sqlV22).find();

        // THEN
        assertTrue(createsTable, "V22 must create reporting.survey_summary");
    }

    @Test
    @Tag("migrations")
    @DisplayName("V22 declares the course, the dimension, the five star counts, the abstentions and the closed flag")
    void script_v22_declaresEveryColumn() {
        // GIVEN
        List<String> columns = List.of("course_id", "dimension", "one_star", "two_stars", "three_stars",
                "four_stars", "five_stars", "abstentions", "survey_closed");

        // WHEN
        List<String> missing = columns.stream()
                .filter(column -> !sqlV22.contains(" " + column + " "))
                .toList();

        // THEN
        assertTrue(missing.isEmpty(), "Missing columns " + missing);
    }

    @Test
    @Tag("migrations")
    @DisplayName("V22 stores no date or time of any kind, so two readings cannot rebuild when an answer arrived")
    void script_v22_declaresNoTemporalColumn() {
        // GIVEN
        List<String> temporalTypes = List.of("timestamp", "timestamptz", "date", "time", "interval", "now()");

        // WHEN
        List<String> used = temporalTypes.stream()
                .filter(type -> Pattern.compile("(^|[^a-z_])" + Pattern.quote(type) + "([^a-z_]|$)")
                        .matcher(sqlV22).find())
                .toList();

        // THEN
        assertTrue(used.isEmpty(), "V22 must not use " + used);
    }

    @Test
    @Tag("migrations")
    @DisplayName("V22 stores no author, student or teacher")
    void script_v22_declaresNoIdentifyingColumn() {
        // GIVEN
        List<String> identifying = List.of("author", "student", "respondent", "user", "teacher", "professor");

        // WHEN
        List<String> mentioned = identifying.stream()
                .filter(sqlV22::contains)
                .toList();

        // THEN
        assertTrue(mentioned.isEmpty(), "V22 must not mention " + mentioned);
    }

    @Test
    @Tag("migrations")
    @DisplayName("The key is the course and the dimension")
    void script_v22_keysByCourseAndDimension() {
        // GIVEN: the normalized V22 script
        String expectedKey = "primary key (course_id, dimension)";

        // WHEN
        boolean declaresKey = sqlV22.contains(expectedKey);

        // THEN
        assertTrue(declaresKey, "V22 must key the table by (course_id, dimension)");
    }

    @Test
    @Tag("migrations")
    @DisplayName("Every count rejects a negative value")
    void script_v22_rejectsNegativeCounts() {
        // GIVEN: the columns that hold a count
        // WHEN
        List<String> unchecked = COUNT_COLUMNS.stream()
                .filter(column -> !sqlV22.contains("check (" + column + " >= 0)"))
                .toList();

        // THEN
        assertTrue(unchecked.isEmpty(), "Missing non-negative check on " + unchecked);
    }

    @Test
    @Tag("migrations")
    @DisplayName("The dimension is course or content")
    void script_v22_limitsTheDimension() {
        // GIVEN: the normalized V22 script
        String expectedCheck = "dimension in ('course', 'content')";

        // WHEN
        boolean limitsDimension = sqlV22.contains(expectedCheck);

        // THEN
        assertTrue(limitsDimension, "V22 must restrict the dimension to COURSE and CONTENT");
    }

    @Test
    @Tag("migrations")
    @DisplayName("No course may be called ALL, the marker of the platform scope used by the RLS of V20")
    void script_v22_rejectsThePlatformScopeMarker() {
        // GIVEN: the normalized V22 script
        String expectedCheck = "check (course_id <> 'all')";

        // WHEN
        boolean rejectsMarker = sqlV22.contains(expectedCheck);

        // THEN
        assertTrue(rejectsMarker, "V22 must reject the course id 'ALL'");
    }

    // -------------------------------------------------------------------------
    // V151 tests: NPS summary table and participation columns
    // -------------------------------------------------------------------------

    @Test
    @Tag("migrations")
    @DisplayName("V151 adds eligible_students and submissions to survey_summary")
    void script_v151_addsEligibleStudentsAndSubmissions() {
        // GIVEN: the normalized V151 script

        // WHEN: checking table alterations

        // THEN: V151 adds eligible_students and submissions with checks
        assertTrue(sqlV151.contains("eligible_students"), "V151 must add eligible_students");
        assertTrue(sqlV151.contains("submissions"), "V151 must add submissions");
        assertTrue(sqlV151.contains("check (eligible_students is null or eligible_students >= 0)")
                || sqlV151.contains("check (eligible_students >= 0)"), "eligible_students must have non-negative check");
        assertTrue(sqlV151.contains("check (submissions is null or submissions >= 0)")
                || sqlV151.contains("check (submissions >= 0)"), "submissions must have non-negative check");
    }

    @Test
    @Tag("migrations")
    @DisplayName("V151 creates reporting.survey_nps_summary table")
    void script_v151_createsSurveyNpsSummaryTable() {
        // GIVEN: normalized V151 script
        Pattern createTable = Pattern.compile("create table (if not exists )?reporting\\.survey_nps_summary");

        // WHEN
        boolean createsTable = createTable.matcher(sqlV151).find();

        // THEN
        assertTrue(createsTable, "V151 must create reporting.survey_nps_summary");
        assertTrue(sqlV151.contains("primary key (course_id)"), "V151 must key NPS summary by course_id");
    }

    @Test
    @Tag("migrations")
    @DisplayName("V151 declares all 10 NPS score columns with non-negative checks")
    void script_v151_declaresNpsScoreColumnsAndChecks() {
        // GIVEN: 10 score columns

        // WHEN: checking column definitions and check constraints
        List<String> missingColumns = NPS_SCORE_COLUMNS.stream()
                .filter(col -> !sqlV151.contains(" " + col + " "))
                .toList();
        List<String> unchecked = NPS_SCORE_COLUMNS.stream()
                .filter(col -> !sqlV151.contains("check (" + col + " >= 0)"))
                .toList();

        // THEN
        assertTrue(missingColumns.isEmpty(), "Missing NPS score columns: " + missingColumns);
        assertTrue(unchecked.isEmpty(), "Missing non-negative checks on NPS scores: " + unchecked);
    }

    @Test
    @Tag("migrations")
    @DisplayName("V151 stores no date or time of any kind in survey_nps_summary")
    void script_v151_declaresNoTemporalColumns() {
        // GIVEN
        List<String> temporalTypes = List.of("timestamp", "timestamptz", "date", "time", "interval");

        // WHEN
        List<String> used = temporalTypes.stream()
                .filter(type -> Pattern.compile("(^|[^a-z_])" + Pattern.quote(type) + "([^a-z_]|$)")
                        .matcher(sqlV151).find())
                .toList();

        // THEN
        assertTrue(used.isEmpty(), "V151 must not declare temporal columns: " + used);
    }

    @Test
    @Tag("migrations")
    @DisplayName("V151 stores no author or teacher columns")
    void script_v151_declaresNoIdentifyingColumns() {
        // GIVEN
        List<String> identifying = List.of("author", "respondent", "user", "teacher", "professor");

        // WHEN
        List<String> mentioned = identifying.stream()
                .filter(sqlV151::contains)
                .toList();

        // THEN
        assertTrue(mentioned.isEmpty(), "V151 must not mention identifying terms: " + mentioned);
    }

    @Test
    @Tag("migrations")
    @DisplayName("V151 enables and forces row level security on survey_nps_summary")
    void script_v151_enforcesRowLevelSecurity() {
        // GIVEN: normalized V151 script

        // WHEN: checking row level security commands

        // THEN: RLS is enabled, forced and policy is created
        assertTrue(sqlV151.contains("alter table reporting.survey_nps_summary enable row level security;"),
                "V151 must enable RLS on survey_nps_summary");
        assertTrue(sqlV151.contains("alter table reporting.survey_nps_summary force row level security;"),
                "V151 must force RLS on survey_nps_summary");
        assertTrue(sqlV151.contains("create policy survey_nps_summary_by_organization_course"),
                "V151 must create RLS policy for survey_nps_summary");
    }
}
