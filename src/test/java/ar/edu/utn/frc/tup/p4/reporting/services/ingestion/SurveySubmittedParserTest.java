package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link SurveySubmittedParser}.
 */
@Tag("unit")
@DisplayName("SurveySubmittedParser unit tests")
class SurveySubmittedParserTest {

    private ObjectMapper objectMapper;
    private SurveySubmittedParser parser;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        parser = new SurveySubmittedParser(objectMapper);
    }

    @Test
    @DisplayName("parse with null or isNull payload returns empty")
    void parse_whenPayloadIsNull_returnsEmpty() {
        // GIVEN
        JsonNode nullNode = null;
        JsonNode jsonNull = objectMapper.nullNode();

        // WHEN / THEN
        assertFalse(parser.parse(nullNode).isPresent());
        assertFalse(parser.parse(jsonNull).isPresent());
    }

    @Test
    @DisplayName("parse with missing or blank courseId returns empty")
    void parse_whenCourseIdMissingOrBlank_returnsEmpty() throws Exception {
        // GIVEN
        JsonNode missingCourse = objectMapper.readTree("{\"dimension\":\"COURSE\",\"stars\":5}");
        JsonNode blankCourse = objectMapper.readTree("{\"course_id\":\"   \",\"dimension\":\"COURSE\",\"stars\":5}");

        // WHEN / THEN
        assertFalse(parser.parse(missingCourse).isPresent());
        assertFalse(parser.parse(blankCourse).isPresent());
    }

    @Test
    @DisplayName("parse with missing, blank or unknown dimension returns empty")
    void parse_whenDimensionInvalid_returnsEmpty() throws Exception {
        // GIVEN
        JsonNode missingDimension = objectMapper.readTree("{\"course_id\":\"COH-1\",\"stars\":5}");
        JsonNode blankDimension = objectMapper.readTree("{\"course_id\":\"COH-1\",\"dimension\":\"  \",\"stars\":5}");
        JsonNode unknownDimension = objectMapper.readTree("{\"course_id\":\"COH-1\",\"dimension\":\"TEACHER\",\"stars\":5}");

        // WHEN / THEN
        assertFalse(parser.parse(missingDimension).isPresent());
        assertFalse(parser.parse(blankDimension).isPresent());
        assertFalse(parser.parse(unknownDimension).isPresent());
    }

    @Test
    @DisplayName("parse parses valid dimensions case-insensitively with trimmed courseId")
    void parse_whenValidDimensions_parsesCorrectly() throws Exception {
        // GIVEN
        JsonNode courseNode = objectMapper.readTree("{\"course_id\":\"  COH-1  \",\"dimension\":\"course\",\"stars\":4}");
        JsonNode contentNode = objectMapper.readTree("{\"course_id\":\"COH-2\",\"dimension\":\"CONTENT\",\"stars\":3}");

        // WHEN
        Optional<SurveySubmittedParser.SurveyAnswered> courseAns = parser.parse(courseNode);
        Optional<SurveySubmittedParser.SurveyAnswered> contentAns = parser.parse(contentNode);

        // THEN
        assertTrue(courseAns.isPresent());
        assertEquals("COH-1", courseAns.get().courseId());
        assertEquals(SurveyDimension.COURSE, courseAns.get().dimension());
        assertEquals(4, courseAns.get().stars());
        assertFalse(courseAns.get().abstention());

        assertTrue(contentAns.isPresent());
        assertEquals("COH-2", contentAns.get().courseId());
        assertEquals(SurveyDimension.CONTENT, contentAns.get().dimension());
        assertEquals(3, contentAns.get().stars());
        assertFalse(contentAns.get().abstention());
    }

    @Test
    @DisplayName("parse clamps stars above 5 down to 5")
    void parse_whenStarsAbove5_clampsTo5() throws Exception {
        // GIVEN
        JsonNode payload = objectMapper.readTree("{\"course_id\":\"COH-1\",\"dimension\":\"COURSE\",\"stars\":9}");

        // WHEN
        Optional<SurveySubmittedParser.SurveyAnswered> result = parser.parse(payload);

        // THEN
        assertTrue(result.isPresent());
        assertEquals(5, result.get().stars());
        assertFalse(result.get().abstention());
    }

    @Test
    @DisplayName("parse with null, zero or negative stars treats as abstention")
    void parse_whenStarsNullOrZeroOrNegative_treatsAsAbstention() throws Exception {
        // GIVEN
        JsonNode nullStars = objectMapper.readTree("{\"course_id\":\"COH-1\",\"dimension\":\"COURSE\"}");
        JsonNode zeroStars = objectMapper.readTree("{\"course_id\":\"COH-1\",\"dimension\":\"COURSE\",\"stars\":0}");
        JsonNode negativeStars = objectMapper.readTree("{\"course_id\":\"COH-1\",\"dimension\":\"COURSE\",\"stars\":-2}");

        // WHEN
        Optional<SurveySubmittedParser.SurveyAnswered> resNull = parser.parse(nullStars);
        Optional<SurveySubmittedParser.SurveyAnswered> resZero = parser.parse(zeroStars);
        Optional<SurveySubmittedParser.SurveyAnswered> resNeg = parser.parse(negativeStars);

        // THEN
        assertTrue(resNull.isPresent());
        assertTrue(resNull.get().abstention());
        assertEquals(0, resNull.get().stars());

        assertTrue(resZero.isPresent());
        assertTrue(resZero.get().abstention());
        assertEquals(0, resZero.get().stars());

        assertTrue(resNeg.isPresent());
        assertTrue(resNeg.get().abstention());
        assertEquals(0, resNeg.get().stars());
    }

    @Test
    @DisplayName("parse with explicit abstention true ignores stars and treats as abstention")
    void parse_whenExplicitAbstentionTrue_treatsAsAbstention() throws Exception {
        // GIVEN
        JsonNode payload = objectMapper.readTree("{\"course_id\":\"COH-1\",\"dimension\":\"COURSE\",\"stars\":5,\"abstention\":true}");

        // WHEN
        Optional<SurveySubmittedParser.SurveyAnswered> result = parser.parse(payload);

        // THEN
        assertTrue(result.isPresent());
        assertTrue(result.get().abstention());
        assertEquals(0, result.get().stars());
    }

    @Test
    @DisplayName("parse with non-object json node returns empty")
    void parse_whenArrayOrScalarNode_returnsEmpty() throws Exception {
        // GIVEN
        JsonNode arrayNode = objectMapper.readTree("[\"item1\"]");

        // WHEN / THEN
        assertFalse(parser.parse(arrayNode).isPresent());
    }
}
