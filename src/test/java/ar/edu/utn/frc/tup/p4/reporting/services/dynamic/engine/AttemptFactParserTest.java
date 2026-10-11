package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@Tag("unit")
class AttemptFactParserTest {

    private static final String EVENT_ID = "evt-1";

    private static final String COMPLETED = AttemptFactParser.CHALLENGE_COMPLETED;

    /** Envelope timestamp of the event: the instant the fact is dated with. */
    private static final Instant OCCURRED_AT = Instant.parse("2026-09-15T14:00:00Z");

    /** Engine contract since 2026-10-04 (camelCase); result.completedAt is on purpose another instant. */
    private static final String ENGINE_CAMEL_CASE = """
            {"resources":{"coins":10.00,"xp":240,"addLive":false,"subtractLive":false,"activeItem":[]},
             "userId":"u-1","courseId":"c-1","challengeId":"ch-1","challengeType":"NORMAL",
             "result":{"status":"APPROVED","score":90,"completedAt":"2026-09-15T13:58:00Z",
                       "attemptNumber":2,"resolutionTime":420.0,"closureReason":null}}
            """;

    /** Format until 2026-10-04; result.completedAt is on purpose another instant. */
    private static final String CONTRACT = """
            {"id_user":"u-1","id_course":"c-1","challenge_id":"ch-1",
             "result":{"status":"APPROVED","score":90,"attempt_number":2,"resolution_time":420,
                       "completedAt":"2026-09-15T13:58:00Z"},"resources":{"xp":240,"coins":10}}
            """;

    private static final String LEGACY_SPANISH = """
            {"intentoId":"int-77412","desafioId":"ch-1","studentId":"u-1","courseId":"c-1",
             "resultado":"APROBADO","tiempoResolucionSegundos":420,"intentosRealizados":2,
             "usoTutorIa":true,"cantidadConsultasIa":3,"xpGanada":240,"parametrosAplicados":{"xpBase":250}}
            """;

    private static final String LEGACY_ENGLISH = """
            {"attemptId":"int-77412","challengeId":"ch-1","studentId":"u-1","courseId":"c-1",
             "result":"APROBADO","resolutionTimeSeconds":420,"attemptsCount":2,"aiTutorUsed":true,
             "aiQueriesCount":3,"xpEarned":240}
            """;

    private final AttemptFactParser parser = new AttemptFactParser(new ObjectMapper());

    private static Stream<Arguments> supportedFormats() {
        return Stream.of(
                arguments("engine contract since 2026-10-04: camelCase ids and a nested result",
                        ENGINE_CAMEL_CASE),
                arguments("until 2026-10-04: snake_case ids and a nested result", CONTRACT),
                arguments("legacy in Spanish, as the consumer still receives it", LEGACY_SPANISH),
                arguments("legacy in English, where result is a plain text", LEGACY_ENGLISH),
                arguments("contract stored twice encoded, as a JSON string",
                        JsonNodeFactory.instance.textNode(CONTRACT).toString()));
    }

    /** Payload with the confirmed ids plus the given extra JSON members. */
    private static String withFields(String members) {
        return "{\"id_user\":\"u-1\",\"id_course\":\"c-1\"," + members + "}";
    }

    private AttemptFact parsed(String payload) {
        return parser.parse(EVENT_ID, COMPLETED, OCCURRED_AT, payload).orElseThrow();
    }

    private static void assertNumber(String expected, BigDecimal actual) {
        if (expected == null) {
            assertNull(actual);
        } else {
            assertNotNull(actual);
            assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("supportedFormats")
    @DisplayName("parse - every supported format gives the same fact, dated by the envelope")
    void parse_supportedFormat_readsEveryField(String format, String payload) {
        // GIVEN / WHEN
        AttemptFact fact = parsed(payload);

        // THEN
        assertEquals("c-1", fact.courseId());
        assertEquals("u-1", fact.studentId());
        assertEquals("ch-1", fact.challengeId());
        assertEquals(OCCURRED_AT, fact.occurredAt());
        assertEquals(AttemptFact.Verdict.APPROVED, fact.verdict());
        assertNumber("420", fact.resolutionSeconds());
        assertNumber("240", fact.xp());
    }

    @Test
    @DisplayName("parse - the engine's camelCase names win over the ones it used until 2026-10-04")
    void parse_camelCaseAndSnakeCaseIds_prefersCamelCase() {
        // GIVEN
        String payload = """
                {"userId":"u-new","id_user":"u-old","courseId":"c-new","id_course":"c-old",
                 "challengeId":"ch-new","challenge_id":"ch-old",
                 "result":{"status":"APPROVED","resolutionTime":30,"resolution_time":99}}
                """;

        // WHEN
        AttemptFact fact = parsed(payload);

        // THEN
        assertEquals("u-new", fact.studentId());
        assertEquals("c-new", fact.courseId());
        assertEquals("ch-new", fact.challengeId());
        assertNumber("30", fact.resolutionSeconds());
    }

    @Test
    @DisplayName("parse - halfway migration: contract names win, legacy names fill the gaps")
    void parse_mixedFormat_prefersContractNames() {
        // GIVEN
        String payload = """
                {"id_user":"u-new","studentId":"u-old","courseId":"c-legacy","challenge_id":"ch-new",
                 "desafioId":"ch-old","result":{"status":"DISAPPROVE"},"resultado":"APROBADO"}
                """;

        // WHEN
        AttemptFact fact = parsed(payload);

        // THEN
        assertEquals("u-new", fact.studentId());
        assertEquals("c-legacy", fact.courseId());
        assertEquals("ch-new", fact.challengeId());
        assertEquals(AttemptFact.Verdict.DISAPPROVED, fact.verdict());
    }

    @Test
    @DisplayName("parse - only the ids: the rest degrades to null and the attempt has no verdict")
    void parse_onlyIds_degradesToNulls() {
        // GIVEN: numeric ids are read as text
        String payload = "{\"id_user\":9843,\"id_course\":101}";

        // WHEN
        AttemptFact fact = parsed(payload);

        // THEN
        assertEquals("9843", fact.studentId());
        assertEquals("101", fact.courseId());
        assertNull(fact.challengeId());
        assertEquals(AttemptFact.Verdict.NONE, fact.verdict());
        assertNull(fact.resolutionSeconds());
        assertNull(fact.xp());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({
        "APPROVED,    APPROVED",
        "approved,    APPROVED",
        "APROBADO,    APPROVED",
        "DISAPPROVE,  DISAPPROVED",
        "DISAPPROVED, DISAPPROVED",
        "Desaprobado, DISAPPROVED",
        "REPROBADO,   DISAPPROVED",
        "PENDING,     NONE",
        "'',          NONE"
    })
    @DisplayName("parse - the status maps to a verdict; an unknown one is activity without verdict")
    void parse_status_mapsToVerdict(String status, AttemptFact.Verdict verdict) {
        // GIVEN
        String payload = withFields("\"result\":{\"status\":\"" + status + "\"}");

        // WHEN
        AttemptFact fact = parsed(payload);

        // THEN
        assertEquals(verdict, fact.verdict());
    }

    @Test
    @DisplayName("parse - an aborted attempt never has a verdict, even if it carries a status")
    void parse_abortedWithStatus_hasNoVerdict() {
        // GIVEN
        String payload = withFields("\"result\":{\"status\":\"APPROVED\"}");

        // WHEN
        Optional<AttemptFact> fact = parser.parse(EVENT_ID, AttemptFactParser.CHALLENGE_ABORTED, OCCURRED_AT, payload);

        // THEN
        assertEquals(AttemptFact.Verdict.NONE, fact.orElseThrow().verdict());
    }

    // Columns: JSON members, then the challenge id, the seconds and the XP expected.
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "\"challenge_id\":\"ch-9\"                                           | ch-9 |      |",
        "\"id_challenge\":\"ch-9\"                                           | ch-9 |      |",
        "\"challengeId\":\"ch-9\"                                            | ch-9 |      |",
        "\"desafioId\":\"ch-9\"                                              | ch-9 |      |",
        "\"challenge_id\":\"  ch-9 \"                                        | ch-9 |      |",
        "\"result\":{\"resolution_time\":95}                                 |      | 95   |",
        "\"resolution_time\":95                                              |      | 95   |",
        "\"resolutionTimeSeconds\":95                                        |      | 95   |",
        "\"tiempoResolucionSegundos\":95                                     |      | 95   |",
        "\"resolution_time\":\"95\"                                          |      | 95   |",
        "\"result\":{\"resolution_time\":\"fast\"},\"resolution_time\":95    |      | 95   |",
        "\"resolution_time\":12.5                                            |      | 12.5 |",
        "\"resources\":{\"xp\":50}                                           |      |      | 50",
        "\"xpEarned\":50                                                     |      |      | 50",
        "\"xpGanada\":0                                                      |      |      | 0"
    })
    @DisplayName("parse - challenge id, resolution time and XP are read from every candidate path")
    void parse_candidatePath_isRead(String members, String challengeId, String seconds, String xp) {
        // GIVEN / WHEN
        AttemptFact fact = parsed(withFields(members));

        // THEN
        assertEquals(challengeId, fact.challengeId());
        assertNumber(seconds, fact.resolutionSeconds());
        assertNumber(xp, fact.xp());
    }

    // Columns: JSON members of result, then whether the attempt is the last one.
    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource(delimiter = '|', value = {
        "\"lastAttempt\":true                                        | true",
        "\"last_attempt\":true                                       | true",
        "\"lastAttempt\":\"TRUE\"                                    | true",
        "\"lastAttempt\":false,\"attemptNumber\":3,\"maxAttempts\":3 | false",
        "\"lastAttempt\":false,\"last_attempt\":true                 | false",
        "\"attemptNumber\":3,\"maxAttempts\":3                       | true",
        "\"attempt_number\":4,\"max_attempts\":3                     | true",
        "\"attemptNumber\":2,\"maxAttempts\":3                       | false",
        "\"attemptNumber\":1,\"maxAttempts\":0                       | false",
        "\"attemptNumber\":null,\"maxAttempts\":1                    | false",
        "\"attemptNumber\":3                                         | false",
        "\"lastAttempt\":\"maybe\",\"attemptNumber\":1,\"maxAttempts\":1 | true",
        "\"status\":\"DISAPPROVE\"                                   | false"
    })
    @DisplayName("parse - lastAttempt is the flag, else attemptNumber reaching maxAttempts, else false")
    void parse_resultMembers_resolveLastAttempt(String members, boolean lastAttempt) {
        // GIVEN / WHEN
        AttemptFact fact = parsed(withFields("\"result\":{" + members + "}"));

        // THEN
        assertEquals(lastAttempt, fact.lastAttempt());
    }

    @Test
    @DisplayName("parse - a legacy payload without attempt data is never the last attempt")
    void parse_legacyWithoutAttemptData_isNotLastAttempt() {
        // GIVEN / WHEN
        AttemptFact fact = parsed(LEGACY_SPANISH);

        // THEN
        assertFalse(fact.lastAttempt());
        assertNull(fact.challengeType());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "\"challengeType\":\"LLM\"                              | LLM",
        "\"challenge_type\":\"lives\"                           | LIVES",
        "\"challengeType\":\" normal \"                         | NORMAL",
        "\"challengeType\":\"LLM\",\"challenge_type\":\"LIVES\" | LLM",
        "\"challengeType\":\"\"                                 |",
        "\"challengeType\":{\"name\":\"LLM\"}                   |"
    })
    @DisplayName("parse - the challenge type is read in upper case from both names, null when unreadable")
    void parse_challengeType_isReadInUpperCase(String members, String challengeType) {
        // GIVEN / WHEN
        AttemptFact fact = parsed(withFields(members));

        // THEN
        assertEquals(challengeType, fact.challengeType());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "\"resolution_time\":-5,\"xpGanada\":-1",
        "\"resolution_time\":\"fast\",\"xpGanada\":\"lots\"",
        "\"resolution_time\":{\"value\":5},\"xpGanada\":[5]",
        "\"resolution_time\":true,\"xpGanada\":false",
        "\"resolution_time\":null,\"xpGanada\":null",
        "\"resolution_time\":1e999,\"xpGanada\":-1e999",
        "\"result\":{\"resolution_time\":1e999,\"resources\":{\"xp\":1e999}}",
        "\"result\":\"APPROVED\",\"resources\":7",
        "\"result\":{\"resources\":{\"xp\":50}}",
        "\"challenge_id\":{\"id\":1}"
    })
    @DisplayName("parse - a number or id that cannot be read degrades to null, the fact is kept")
    void parse_unreadableOptionalFields_degradeToNull(String members) {
        // GIVEN / WHEN
        AttemptFact fact = parsed(withFields(members));

        // THEN
        assertNull(fact.resolutionSeconds());
        assertNull(fact.xp());
        assertNull(fact.challengeId());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "",
        "   ",
        "{not json",
        "[]",
        "\"text\"",
        "\"\\\"text twice encoded\\\"\"",
        "null",
        "42",
        "{}",
        "{\"id_user\":\"u-1\"}",
        "{\"id_course\":\"c-1\"}",
        "{\"id_user\":\"  \",\"id_course\":\"c-1\"}",
        "{\"id_user\":{\"id\":1},\"id_course\":\"c-1\"}",
        "{\"id_user\":null,\"id_course\":\"c-1\"}"
    })
    @DisplayName("parse - a payload without a readable course and student is skipped, never thrown")
    void parse_unusablePayload_returnsEmpty(String payload) {
        // GIVEN / WHEN
        Optional<AttemptFact> fact = parser.parse(EVENT_ID, COMPLETED, OCCURRED_AT, payload);

        // THEN
        assertEquals(Optional.empty(), fact);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"CHALLENGE_STARTED", "challenge_completed", ""})
    @DisplayName("parse - an event type that does not close an attempt is skipped")
    void parse_otherEventType_returnsEmpty(String eventType) {
        // GIVEN / WHEN
        Optional<AttemptFact> fact = parser.parse(EVENT_ID, eventType, OCCURRED_AT, CONTRACT);

        // THEN
        assertEquals(Optional.empty(), fact);
    }

    @Test
    @DisplayName("parse - an event without timestamp cannot be placed in a period and is skipped")
    void parse_missingOccurredAt_returnsEmpty() {
        // GIVEN / WHEN
        Optional<AttemptFact> fact = parser.parse(EVENT_ID, COMPLETED, null, CONTRACT);

        // THEN
        assertEquals(Optional.empty(), fact);
    }

    @Test
    @DisplayName("EVENT_TYPES - the engine reads completed and aborted attempts, nothing else")
    void eventTypes_constant_listsTheTwoClosingEvents() {
        // GIVEN / WHEN / THEN
        assertEquals(List.of("CHALLENGE_COMPLETED", "CHALLENGE_ABORTED"), AttemptFactParser.EVENT_TYPES);
    }
}
