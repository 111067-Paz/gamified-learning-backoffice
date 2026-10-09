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
import static org.junit.jupiter.api.Assertions.assertTrue;

class RosterEnrollmentParserTest {

    private static final OffsetDateTime OCCURRED_AT = OffsetDateTime.of(2026, 10, 1, 12, 0, 0, 0, ZoneOffset.UTC);

    private RosterEnrollmentParser parser;

    @BeforeEach
    void setUp() {
        parser = new RosterEnrollmentParser(new ObjectMapper());
    }

    private static IngestedEvent event(String payload) {
        IngestedEvent event = new IngestedEvent();
        event.setEventId("evt-r");
        event.setEventType(RosterEnrollmentParser.ROSTER_UPDATED);
        event.setOccurredAt(OCCURRED_AT);
        event.setPayload(payload);
        return event;
    }

    @Test
    @DisplayName("An enrollment in camelCase is read with its enrolledAt")
    void parse_camelCaseEnrollment_returnsIt() {
        // WHEN
        Optional<RosterEnrollment> enrollment = parser.parse(event(
                "{\"courseId\":\"c-1\",\"studentId\":\"u-1\",\"change\":\"ENROLLED\","
                        + "\"enrolledAt\":\"2026-09-15T10:00:00Z\"}"));

        // THEN
        assertEquals(Optional.of(new RosterEnrollment("c-1", "u-1",
                OffsetDateTime.of(2026, 9, 15, 10, 0, 0, 0, ZoneOffset.UTC))), enrollment);
    }

    @Test
    @DisplayName("Snake case ids are accepted and a missing enrolledAt uses the envelope instant")
    void parse_snakeCaseWithoutEnrolledAt_usesOccurredAt() {
        // WHEN
        Optional<RosterEnrollment> enrollment = parser.parse(event("{\"id_course\":\"c-1\",\"id_user\":\"u-1\"}"));

        // THEN
        assertEquals(Optional.of(new RosterEnrollment("c-1", "u-1", OCCURRED_AT)), enrollment);
    }

    @Test
    @DisplayName("Unenrollments are not projected until V19 can mark them")
    void parse_unenrollment_returnsEmpty() {
        // WHEN
        Optional<RosterEnrollment> enrollment = parser.parse(event(
                "{\"courseId\":\"c-1\",\"studentId\":\"u-1\",\"action\":\"removed\"}"));

        // THEN
        assertTrue(enrollment.isEmpty());
    }

    @Test
    @DisplayName("A missing course with a present student is skipped")
    void parse_missingCourse_returnsEmpty() {
        // WHEN
        Optional<RosterEnrollment> enrollment = parser.parse(event("{\"studentId\":\"u-1\"}"));

        // THEN
        assertTrue(enrollment.isEmpty());
    }

    @Test
    @DisplayName("Missing ids or unreadable payloads are skipped without failing")
    void parse_badPayloads_returnEmpty() {
        assertTrue(parser.parse(event("{\"courseId\":\"c-1\"}")).isEmpty());
        assertTrue(parser.parse(event("{ not json")).isEmpty());
        assertTrue(parser.parse(event(null)).isEmpty());
        assertTrue(parser.parse(event("[1,2]")).isEmpty());
    }

    @Test
    @DisplayName("An enrolled_at snake_case timestamp is read instead of the envelope")
    void parse_snakeCaseEnrolledAt_readsIt() {
        // WHEN
        Optional<RosterEnrollment> enrollment = parser.parse(event(
                "{\"id_course\":\"c-1\",\"id_user\":\"u-1\",\"enrolled_at\":\"2026-09-20T08:00:00Z\"}"));

        // THEN
        assertEquals(Optional.of(new RosterEnrollment("c-1", "u-1",
                OffsetDateTime.of(2026, 9, 20, 8, 0, 0, 0, ZoneOffset.UTC))), enrollment);
    }

    @Test
    @DisplayName("A DROPPED change is treated as an unenrollment and skipped")
    void parse_droppedChange_returnsEmpty() {
        // WHEN
        Optional<RosterEnrollment> enrollment = parser.parse(event(
                "{\"courseId\":\"c-1\",\"studentId\":\"u-1\",\"change\":\"DROPPED\"}"));

        // THEN
        assertTrue(enrollment.isEmpty());
    }

    @Test
    @DisplayName("A blank change field is ignored and the enrollment is projected")
    void parse_blankChange_isIgnored() {
        // WHEN
        Optional<RosterEnrollment> enrollment = parser.parse(event(
                "{\"courseId\":\"c-1\",\"studentId\":\"u-1\",\"change\":\"   \"}"));

        // THEN
        assertEquals(Optional.of(new RosterEnrollment("c-1", "u-1", OCCURRED_AT)), enrollment);
    }
}
