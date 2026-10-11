package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChallengeOutcomeParserTest {

    private static final OffsetDateTime OCCURRED_AT = OffsetDateTime.of(2026, 10, 1, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime RECEIVED_AT = OCCURRED_AT.plusSeconds(2);

    private ChallengeOutcomeParser parser;

    @BeforeEach
    void setUp() {
        parser = new ChallengeOutcomeParser(new ObjectMapper());
    }

    private static IngestedEvent event(String eventType, String payload) {
        IngestedEvent event = new IngestedEvent();
        event.setEventId("evt-1");
        event.setEventType(eventType);
        event.setOccurredAt(OCCURRED_AT);
        event.setReceivedAt(RECEIVED_AT);
        event.setPayload(payload);
        return event;
    }

    private static String contractPayload(String status, String completedAt) {
        String statusJson = status == null ? "null" : "\"" + status + "\"";
        return """
                {"userId":"u-1","courseId":"c-1","challengeId":"ch-1",
                 "result":{"status":%s,"attemptNumber":2,"completedAt":"%s"}}
                """.formatted(statusJson, completedAt);
    }

    @Test
    @DisplayName("Contract format APPROVED: reads userId, courseId and result.completedAt")
    void parse_contractFormatApproved_returnsApprovedWithCompletedAt() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("APPROVED", "2026-10-01T11:50:00Z")));

        // THEN
        assertEquals(Optional.of(new ChallengeOutcome("c-1", "u-1", "ch-1", null, false, ChallengeVerdict.APPROVED,
                OffsetDateTime.of(2026, 10, 1, 11, 50, 0, 0, ZoneOffset.UTC), false)), outcome);
    }

    @Test
    @DisplayName("Contract format DISAPPROVE (as T03 spells it) counts as a failure")
    void parse_contractFormatDisapprove_returnsDisapproved() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("DISAPPROVE", "2026-10-01T11:50:00Z")));

        // THEN
        assertEquals(ChallengeVerdict.DISAPPROVED, outcome.orElseThrow().verdict());
    }

    @Test
    @DisplayName("CHALLENGE_ABORTED has no verdict, only activity")
    void parse_abortedWithNullStatus_returnsNoneVerdict() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_ABORTED,
                contractPayload(null, "2026-10-01T11:50:00Z")));

        // THEN
        assertEquals(ChallengeVerdict.NONE, outcome.orElseThrow().verdict());
    }

    @Test
    @DisplayName("An aborted attempt never counts, even if it carries a status")
    void parse_abortedWithStatus_stillReturnsNoneVerdict() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_ABORTED,
                contractPayload("APPROVED", "2026-10-01T11:50:00Z")));

        // THEN
        assertEquals(ChallengeVerdict.NONE, outcome.orElseThrow().verdict());
    }

    @Test
    @DisplayName("Legacy format (resultado, studentId, courseId) is still read, dated by the envelope")
    void parse_legacyFormatAprobado_returnsApprovedAtOccurredAt() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"studentId\":\"u-2\",\"courseId\":\"c-2\",\"resultado\":\"aprobado\"}"));

        // THEN
        assertEquals(Optional.of(new ChallengeOutcome("c-2", "u-2", ChallengeVerdict.APPROVED, OCCURRED_AT)),
                outcome);
    }

    @Test
    @DisplayName("Legacy DESAPROBADO counts as a failure")
    void parse_legacyFormatDesaprobado_returnsDisapproved() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"studentId\":\"u-2\",\"courseId\":\"c-2\",\"resultado\":\"DESAPROBADO\"}"));

        // THEN
        assertEquals(ChallengeVerdict.DISAPPROVED, outcome.orElseThrow().verdict());
    }

    @Test
    @DisplayName("An unknown status is activity only, never a pass or a failure")
    void parse_unknownStatus_returnsNoneVerdict() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("PENDING", "2026-10-01T11:50:00Z")));

        // THEN
        assertEquals(ChallengeVerdict.NONE, outcome.orElseThrow().verdict());
    }

    @Test
    @DisplayName("An invalid completedAt falls back to the envelope instant")
    void parse_invalidCompletedAt_fallsBackToOccurredAt() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("APPROVED", "yesterday")));

        // THEN
        assertEquals(OCCURRED_AT, outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("A completedAt after the receipt is capped to it, so a skewed clock never freezes the activity")
    void parse_completedAtAfterReceipt_isCappedToReceivedAt() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("APPROVED", "2026-12-31T00:00:00Z")));

        // THEN
        assertEquals(RECEIVED_AT, outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("A producer clock running ahead moves the envelope too: only the receipt bounds the activity")
    void parse_envelopeAndCompletedAtAhead_isCappedToReceivedAt() {
        // GIVEN: T03's clock is three hours ahead, in the envelope and in the result
        IngestedEvent ahead = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("APPROVED", RECEIVED_AT.plusHours(3).toString()));
        ahead.setOccurredAt(RECEIVED_AT.plusHours(3));

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(ahead);

        // THEN
        assertEquals(RECEIVED_AT, outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("A legacy event dated by an envelope ahead of the receipt is capped too")
    void parse_legacyEnvelopeAhead_isCappedToReceivedAt() {
        // GIVEN
        IngestedEvent ahead = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"studentId\":\"u-2\",\"courseId\":\"c-2\",\"resultado\":\"APROBADO\"}");
        ahead.setOccurredAt(RECEIVED_AT.plusHours(3));

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(ahead);

        // THEN
        assertEquals(RECEIVED_AT, outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("A completedAt before the receipt is kept as sent")
    void parse_completedAtBeforeReceipt_isKept() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("APPROVED", OCCURRED_AT.toString())));

        // THEN
        assertEquals(OCCURRED_AT, outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("Without a completedAt nor an envelope instant the outcome keeps a null instant")
    void parse_noCompletedAtNorOccurredAt_keepsNullInstant() {
        // GIVEN
        IngestedEvent withoutInstant = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"courseId\":\"c-1\",\"userId\":\"u-1\"}");
        withoutInstant.setOccurredAt(null);

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(withoutInstant);

        // THEN
        assertTrue(outcome.isPresent());
        assertNull(outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("Without a receipt instant the completedAt is kept as sent")
    void parse_nullReceivedAt_keepsCompletedAt() {
        // GIVEN
        IngestedEvent withoutReceipt = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"courseId\":\"c-1\",\"userId\":\"u-1\"}");
        withoutReceipt.setReceivedAt(null);

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(withoutReceipt);

        // THEN
        assertTrue(outcome.isPresent());
        assertEquals(OCCURRED_AT, outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("Without a student the event cannot be attributed and is skipped")
    void parse_missingStudent_returnsEmpty() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"id_course\":\"c-1\",\"result\":{\"status\":\"APPROVED\"}}"));

        // THEN
        assertTrue(outcome.isEmpty());
    }

    @Test
    @DisplayName("Blank ids count as missing")
    void parse_blankCourse_returnsEmpty() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"studentId\":\"u-2\",\"courseId\":\"  \",\"resultado\":\"APROBADO\"}"));

        // THEN
        assertTrue(outcome.isEmpty());
    }

    @Test
    @DisplayName("Mid-migration: nested result with the ids still at the root under their legacy names")
    void parse_nestedResultWithLegacyIds_readsLegacyIds() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                """
                {"studentId":"u-3","courseId":"c-3",
                 "result":{"status":"APPROVED","completedAt":"2026-10-01T11:50:00Z"}}
                """));

        // THEN
        assertEquals(Optional.of(new ChallengeOutcome("c-3", "u-3", ChallengeVerdict.APPROVED,
                OffsetDateTime.of(2026, 10, 1, 11, 50, 0, 0, ZoneOffset.UTC))), outcome);
    }

    @Test
    @DisplayName("Mid-migration: contract ids with the legacy resultado still at the root")
    void parse_contractIdsWithLegacyResultado_readsResultado() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"id_user\":\"u-4\",\"id_course\":\"c-4\",\"resultado\":\"DESAPROBADO\"}"));

        // THEN
        assertEquals(Optional.of(new ChallengeOutcome("c-4", "u-4", ChallengeVerdict.DISAPPROVED, OCCURRED_AT)),
                outcome);
    }

    @Test
    @DisplayName("Format published until 2026-10-04 (id_user, id_course) is still read from stored events")
    void parse_snakeCaseIdsBeforeTheMigration_readsSnakeCaseIds() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                """
                {"id_user":"u-5","id_course":"c-5",
                 "result":{"status":"DISAPPROVE","completedAt":"2026-10-01T11:50:00Z"}}
                """));

        // THEN
        assertEquals(Optional.of(new ChallengeOutcome("c-5", "u-5", ChallengeVerdict.DISAPPROVED,
                OffsetDateTime.of(2026, 10, 1, 11, 50, 0, 0, ZoneOffset.UTC))), outcome);
    }

    @Test
    @DisplayName("When both names are sent, the contract one wins")
    void parse_bothNamesPresent_prefersContractNames() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                """
                {"userId":"u-new","id_user":"u-old","studentId":"u-older","courseId":"c-new","id_course":"c-old",
                 "resultado":"DESAPROBADO","result":{"status":"APPROVED"}}
                """));

        // THEN
        assertEquals(new ChallengeOutcome("c-new", "u-new", ChallengeVerdict.APPROVED, OCCURRED_AT),
                outcome.orElseThrow());
    }

    @Test
    @DisplayName("Unreadable, missing or non-object payloads are skipped without failing")
    void parse_badPayloads_returnEmpty() {
        assertTrue(parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED, "{ not json")).isEmpty());
        assertTrue(parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED, null)).isEmpty());
        assertTrue(parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED, "\"text\"")).isEmpty());
    }

    @Test
    @DisplayName("A lowercase status under the contract result is still normalized to a verdict")
    void parse_lowercaseApprovedUnderContract_isApproved() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("approved", "2026-10-01T11:50:00Z")));

        // THEN
        assertEquals(ChallengeVerdict.APPROVED, outcome.orElseThrow().verdict());
    }

    @Test
    @DisplayName("A completedAt exactly at the receipt instant is kept as sent")
    void parse_completedAtExactlyAtReceipt_isKept() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("APPROVED", RECEIVED_AT.toString())));

        // THEN
        assertEquals(RECEIVED_AT, outcome.orElseThrow().completedAt());
    }

    @Test
    @DisplayName("A null contract courseId falls back to the legacy id_course name")
    void parse_nullContractCourse_fallsBackToLegacyName() {
        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"courseId\":null,\"id_course\":\"c-legacy\",\"userId\":\"u-1\",\"resultado\":\"APROBADO\"}"));

        // THEN
        assertEquals("c-legacy", outcome.orElseThrow().courseId());
    }

    @Test
    @DisplayName("Contract resources.subtractLive=true consumes a life")
    void parse_subtractLiveTrue_isReadFromResources() {
        // GIVEN
        IngestedEvent event = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"userId\":\"u-1\",\"courseId\":\"c-1\",\"resources\":{\"subtractLive\":true},"
                        + "\"result\":{\"status\":\"APPROVED\",\"completedAt\":\"2026-10-01T11:50:00Z\"}}");

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event);

        // THEN
        assertTrue(outcome.orElseThrow().subtractLive());
    }

    @Test
    @DisplayName("Contract resources.subtractLive=false spends no life")
    void parse_subtractLiveFalse_isReadFromResources() {
        // GIVEN
        IngestedEvent event = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"userId\":\"u-1\",\"courseId\":\"c-1\",\"resources\":{\"subtractLive\":false},"
                        + "\"result\":{\"status\":\"APPROVED\",\"completedAt\":\"2026-10-01T11:50:00Z\"}}");

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event);

        // THEN
        assertFalse(outcome.orElseThrow().subtractLive());
    }

    @Test
    @DisplayName("Legacy events without resources.subtractLive spend no life")
    void parse_missingSubtractLive_spendsNoLife() {
        // GIVEN
        IngestedEvent event = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                contractPayload("APPROVED", "2026-10-01T11:50:00Z"));

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event);

        // THEN
        assertFalse(outcome.orElseThrow().subtractLive());
    }

    @Test
    @DisplayName("An aborted attempt never consumes a life, whatever resources say")
    void parse_abortedWithSubtractLiveTrue_spendsNoLife() {
        // GIVEN
        IngestedEvent event = event(ChallengeOutcomeParser.CHALLENGE_ABORTED,
                "{\"userId\":\"u-1\",\"courseId\":\"c-1\",\"resources\":{\"subtractLive\":true},"
                        + "\"result\":{\"status\":null}}");

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event);

        // THEN
        assertFalse(outcome.orElseThrow().subtractLive());
    }

    @Test
    @DisplayName("A broken subtractLive value is read as no life spent")
    void parse_subtractLiveNotBoolean_spendsNoLife() {
        // GIVEN
        IngestedEvent event = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"userId\":\"u-1\",\"courseId\":\"c-1\",\"resources\":{\"subtractLive\":\"not-a-boolean\"},"
                        + "\"result\":{\"status\":\"APPROVED\",\"completedAt\":\"2026-10-01T11:50:00Z\"}}");

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event);

        // THEN
        assertFalse(outcome.orElseThrow().subtractLive());
    }

    @Test
    @DisplayName("An empty resources object is read as no life spent")
    void parse_emptyResources_spendsNoLife() {
        // GIVEN
        IngestedEvent event = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"userId\":\"u-1\",\"courseId\":\"c-1\",\"resources\":{},"
                        + "\"result\":{\"status\":\"APPROVED\",\"completedAt\":\"2026-10-01T11:50:00Z\"}}");

        // WHEN
        Optional<ChallengeOutcome> outcome = parser.parse(event);

        // THEN
        assertFalse(outcome.orElseThrow().subtractLive());
    }
}
