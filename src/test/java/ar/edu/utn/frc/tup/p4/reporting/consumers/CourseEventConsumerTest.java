package ar.edu.utn.frc.tup.p4.reporting.consumers;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

class CourseEventConsumerTest {

    private static final String TOPIC = "course.events";
    private static final String ROSTER_UPDATED_ENVELOPE = "{"
            + "\"eventId\":\"29d0e1f2-a3b4-4567-89cd-012345678901\",\"eventType\":\"ROSTER_UPDATED\","
            + "\"eventVersion\":1,\"timestamp\":\"2026-09-19T15:25:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"payload\":{\"courseId\":\"cur-2026-2w2\",\"action\":\"ENROLL\",\"studentId\":\"alu-9843\"}}";
    private static final String SURVEY_SUBMITTED_ENVELOPE = "{"
            + "\"eventId\":\"3ae1f2a3-b4c5-4678-90de-123456789012\",\"eventType\":\"SURVEY_SUBMITTED\","
            + "\"eventVersion\":1,\"timestamp\":\"2026-09-19T15:30:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"payload\":{\"courseId\":\"cur-2026-2w2\",\"satisfaccionGeneral\":4.5}}";
    private static final String MALFORMED_ENVELOPE = "{ not a json }";
    private static final String MISSING_EVENT_TYPE = "{\"eventId\":\"evt-1\",\"payload\":{}}";

    private CourseEventConsumer courseEventConsumer;

    @BeforeEach
    void setUp() {
        courseEventConsumer = new CourseEventConsumer(new ObjectMapper());
    }

    private ConsumerRecord<String, String> record(String key, String value) {
        return new ConsumerRecord<>(TOPIC, 0, 0L, key, value);
    }

    @Test
    @DisplayName("A ROSTER_UPDATED envelope is accepted without throwing")
    void onCourseEvent_rosterUpdated_doesNotThrow() {
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A SURVEY_SUBMITTED envelope is accepted without throwing")
    void onCourseEvent_surveySubmitted_doesNotThrow() {
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A malformed envelope is logged and does not throw")
    void onCourseEvent_malformedEnvelope_doesNotThrow() {
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record(null, MALFORMED_ENVELOPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("An envelope missing eventType is logged and does not throw")
    void onCourseEvent_missingEventType_doesNotThrow() {
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record(null, MISSING_EVENT_TYPE)))
                .doesNotThrowAnyException();
    }
}
