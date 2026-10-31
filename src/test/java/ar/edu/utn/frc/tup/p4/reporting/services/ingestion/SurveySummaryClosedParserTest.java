package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("Unit tests for SurveySummaryClosedParser (contract §7.1 and rule A7)")
class SurveySummaryClosedParserTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private SurveySummaryClosedParser parser;

    @BeforeEach
    void setUp() {
        parser = new SurveySummaryClosedParser(OBJECT_MAPPER);
    }

    @Test
    @DisplayName("Parses valid full payload matching contract §7.1 example")
    void parse_validContractExamplePayload_returnsCompleteSummary() throws Exception {
        // GIVEN: payload from contract §7.1
        String json = "{\n"
                + "  \"course_id\": \"cur-cohorte-uuid-1\",\n"
                + "  \"eligible_students\": 40,\n"
                + "  \"submissions\": 31,\n"
                + "  \"csat\": {\n"
                + "    \"distribution\": { \"1\": 1, \"2\": 2, \"3\": 5, \"4\": 12, \"5\": 8 },\n"
                + "    \"abstentions\": 3\n"
                + "  },\n"
                + "  \"nps\": {\n"
                + "    \"distribution\": {\n"
                + "      \"1\": 0, \"2\": 0, \"3\": 1, \"4\": 0, \"5\": 1,\n"
                + "      \"6\": 4, \"7\": 4, \"8\": 6, \"9\": 8, \"10\": 7\n"
                + "    }\n"
                + "  }\n"
                + "}";
        JsonNode payload = OBJECT_MAPPER.readTree(json);

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isPresent();
        SurveySummaryClosed result = parsed.get();
        assertThat(result.courseId()).isEqualTo("cur-cohorte-uuid-1");
        assertThat(result.eligibleStudents()).isEqualTo(40);
        assertThat(result.submissions()).isEqualTo(31);

        assertThat(result.csatCounts()).isNotNull();
        assertThat(result.csatCounts().oneStar()).isEqualTo(1);
        assertThat(result.csatCounts().twoStars()).isEqualTo(2);
        assertThat(result.csatCounts().threeStars()).isEqualTo(5);
        assertThat(result.csatCounts().fourStars()).isEqualTo(12);
        assertThat(result.csatCounts().fiveStars()).isEqualTo(8);
        assertThat(result.csatCounts().abstentions()).isEqualTo(3);

        assertThat(result.npsCounts()).isNotNull();
        assertThat(result.npsCounts().score1()).isEqualTo(0);
        assertThat(result.npsCounts().score2()).isEqualTo(0);
        assertThat(result.npsCounts().score3()).isEqualTo(1);
        assertThat(result.npsCounts().score4()).isEqualTo(0);
        assertThat(result.npsCounts().score5()).isEqualTo(1);
        assertThat(result.npsCounts().score6()).isEqualTo(4);
        assertThat(result.npsCounts().score7()).isEqualTo(4);
        assertThat(result.npsCounts().score8()).isEqualTo(6);
        assertThat(result.npsCounts().score9()).isEqualTo(8);
        assertThat(result.npsCounts().score10()).isEqualTo(7);
    }

    @Test
    @DisplayName("CSAT block is optional: payload without csat parses with null csatCounts")
    void parse_csatOmitted_returnsSurveySummaryClosedWithNullCsat() throws Exception {
        // GIVEN
        String json = "{\n"
                + "  \"course_id\": \"cur-cohorte-uuid-1\",\n"
                + "  \"eligible_students\": 40,\n"
                + "  \"submissions\": 31,\n"
                + "  \"nps\": {\n"
                + "    \"distribution\": { \"1\": 0, \"2\": 0, \"3\": 1, \"4\": 0, \"5\": 0, \"6\": 0, \"7\": 0, \"8\": 0, \"9\": 1, \"10\": 1 }\n"
                + "  }\n"
                + "}";
        JsonNode payload = OBJECT_MAPPER.readTree(json);

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isPresent();
        assertThat(parsed.get().csatCounts()).isNull();
        assertThat(parsed.get().npsCounts()).isNotNull();
    }

    @Test
    @DisplayName("NPS block is optional: payload without nps parses with null npsCounts")
    void parse_npsOmitted_returnsSurveySummaryClosedWithNullNps() throws Exception {
        // GIVEN
        String json = "{\n"
                + "  \"course_id\": \"cur-cohorte-uuid-1\",\n"
                + "  \"eligible_students\": 40,\n"
                + "  \"submissions\": 31,\n"
                + "  \"csat\": {\n"
                + "    \"distribution\": { \"1\": 1, \"2\": 2, \"3\": 3, \"4\": 4, \"5\": 5 },\n"
                + "    \"abstentions\": 0\n"
                + "  }\n"
                + "}";
        JsonNode payload = OBJECT_MAPPER.readTree(json);

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isPresent();
        assertThat(parsed.get().csatCounts()).isNotNull();
        assertThat(parsed.get().npsCounts()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"teacher\": \"Dr. Smith\"",
            "\"professor\": \"Jane Doe\"",
            "\"docente\": \"Juan\"",
            "\"author\": \"user-123\"",
            "\"author_id\": \"alu-456\"",
            "\"submitted_at\": \"2026-12-01T03:00:00Z\"",
            "\"timestamp\": \"2026-12-01T03:00:00Z\"",
            "\"date\": \"2026-12-01\"",
            "\"time\": \"14:30:00\"",
            "\"created_at\": \"2026-12-01\"",
            "\"updated_at\": \"2026-12-01\""
    })
    @DisplayName("A7 rule: any forbidden field identifying a date, teacher, or author causes payload to be discarded")
    void parse_payloadWithForbiddenFields_returnsEmpty(String forbiddenSnippet) throws Exception {
        // GIVEN
        String json = "{\n"
                + "  \"course_id\": \"cur-cohorte-uuid-1\",\n"
                + "  \"eligible_students\": 40,\n"
                + "  \"submissions\": 31,\n"
                + "  " + forbiddenSnippet + "\n"
                + "}";
        JsonNode payload = OBJECT_MAPPER.readTree(json);

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN: discarded (sent to DLT by caller)
        assertThat(parsed).isEmpty();
    }

    @Test
    @DisplayName("Discard payload with forbidden field nested inside csat or nps")
    void parse_nestedForbiddenField_returnsEmpty() throws Exception {
        // GIVEN
        String json = "{\n"
                + "  \"course_id\": \"cur-cohorte-uuid-1\",\n"
                + "  \"csat\": {\n"
                + "    \"distribution\": { \"1\": 1 },\n"
                + "    \"teacher_name\": \"Prof. X\"\n"
                + "  }\n"
                + "}";
        JsonNode payload = OBJECT_MAPPER.readTree(json);

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ALL",
            "   ",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" // 65 chars
    })
    @DisplayName("Invalid courseId returns empty")
    void parse_invalidCourseId_returnsEmpty(String invalidCourseId) throws Exception {
        // GIVEN
        String json = "{\n"
                + "  \"course_id\": \"" + invalidCourseId + "\",\n"
                + "  \"submissions\": 5\n"
                + "}";
        JsonNode payload = OBJECT_MAPPER.readTree(json);

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isEmpty();
    }

    @Test
    @DisplayName("Negative count in csat or nps returns empty")
    void parse_negativeCounts_returnsEmpty() throws Exception {
        // GIVEN: negative stars
        String json = "{\n"
                + "  \"course_id\": \"cur-1\",\n"
                + "  \"csat\": {\n"
                + "    \"distribution\": { \"1\": -5 }\n"
                + "  }\n"
                + "}";
        JsonNode payload = OBJECT_MAPPER.readTree(json);

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isEmpty();
    }

    @Test
    @DisplayName("Submissions are required: PAR-18 is measured on people, so a payload without them is discarded (R3)")
    void parse_submissionsOmitted_returnsEmpty() throws Exception {
        // GIVEN
        JsonNode payload = OBJECT_MAPPER.readTree("{\"course_id\": \"cur-1\", \"eligible_students\": 40,"
                + " \"csat\": {\"distribution\": {\"1\": 9}}}");

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isEmpty();
    }

    @Test
    @DisplayName("More submissions than eligible students is inconsistent and is discarded")
    void parse_submissionsAboveEligible_returnsEmpty() throws Exception {
        // GIVEN
        JsonNode payload = OBJECT_MAPPER.readTree("{\"course_id\": \"cur-1\", \"eligible_students\": 10,"
                + " \"submissions\": 11}");

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isEmpty();
    }

    @Test
    @DisplayName("NPS has one question, so more NPS answers than submissions is inconsistent and is discarded")
    void parse_npsAnswersAboveSubmissions_returnsEmpty() throws Exception {
        // GIVEN
        JsonNode payload = OBJECT_MAPPER.readTree("{\"course_id\": \"cur-1\", \"eligible_students\": 40,"
                + " \"submissions\": 5, \"nps\": {\"distribution\": {\"9\": 4, \"10\": 2}}}");

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isEmpty();
    }

    @Test
    @DisplayName("Submissions equal to eligible students and NPS answers equal to submissions are accepted")
    void parse_boundaryTotals_returnsSummary() throws Exception {
        // GIVEN
        JsonNode payload = OBJECT_MAPPER.readTree("{\"course_id\": \"cur-1\", \"eligible_students\": 6,"
                + " \"submissions\": 6, \"nps\": {\"distribution\": {\"9\": 4, \"10\": 2}}}");

        // WHEN
        Optional<SurveySummaryClosed> parsed = parser.parse(payload);

        // THEN
        assertThat(parsed).isPresent();
    }

    @Test
    @DisplayName("Null or null-node payload returns empty")
    void parse_nullPayload_returnsEmpty() {
        // GIVEN
        JsonNode nullNode = OBJECT_MAPPER.nullNode();

        // WHEN
        Optional<SurveySummaryClosed> fromNull = parser.parse(null);
        Optional<SurveySummaryClosed> fromNullNode = parser.parse(nullNode);

        // THEN
        assertThat(fromNull).isEmpty();
        assertThat(fromNullNode).isEmpty();
    }
}
