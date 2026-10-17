package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.configs.SurveyIngestionProperties;
import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionOutcome;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionRecorder;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyIngestionService;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveySubmittedParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("unit")
class CourseEventConsumerTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final String TOPIC = "courses.events";
    private static final String CONSUMER_NAME = "courses-lifecycle-consumer";
    private static final String ROSTER_UPDATED_ENVELOPE = "{"
            + "\"event_id\":\"29d0e1f2-a3b4-4567-89cd-012345678901\",\"event_type\":\"ROSTER_UPDATED\","
            + "\"event_version\":1,\"timestamp\":\"2026-09-19T15:25:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"payload\":{\"course_id\":\"cur-2026-2w2\",\"action\":\"ENROLL\",\"student_id\":\"alu-9843\"}}";
    private static final String SURVEY_SUBMITTED_ENVELOPE = "{"
            + "\"event_id\":\"3ae1f2a3-b4c5-4678-90de-123456789012\",\"event_type\":\"SURVEY_SUBMITTED\","
            + "\"event_version\":1,\"timestamp\":\"2026-09-19T15:30:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"payload\":{\"course_id\":\"cur-2026-2w2\",\"satisfaccion_general\":4.5}}";
    private static final String MALFORMED_ENVELOPE = "{ not a json }";
    private static final String MISSING_EVENT_TYPE = "{\"event_id\":\"4b1e2c3d-0004-4a5b-8c6d-000000000004\",\"payload\":{}}";
    private static final String MISSING_EVENT_ID = "{\"event_type\":\"ROSTER_UPDATED\",\"payload\":{}}";

    private FakeProcessedEventRegistry processedEventRegistry;
    private FakeDeadLetterPublisher deadLetterPublisher;
    private FakeIngestionRecorder ingestionRecorder;

    private SurveySubmittedParser surveyParser;
    private SurveyIngestionService surveyIngestion;
    private SurveyIngestionProperties surveyIngestionProperties;
    private final List<SurveySubmittedParser.SurveyAnswered> recordedAnswers = new ArrayList<>();

    private CourseEventConsumer courseEventConsumer;

    static class FakeProcessedEventRegistry implements ProcessedEventRegistry {
        boolean shouldProcess = true;
        final List<String> calls = new ArrayList<>();

        @Override
        public boolean shouldProcess(String eventId, String eventType, String sourceTopic, String consumer) {
            calls.add(eventId + ":" + eventType + ":" + sourceTopic + ":" + consumer);
            return shouldProcess;
        }
    }

    record DltCall(String sourceTopic, String key, String value, String reason) {}

    static class FakeDeadLetterPublisher implements DeadLetterPublisher {
        final List<DltCall> calls = new ArrayList<>();

        @Override
        public void publish(String sourceTopic, String key, String value, String reason) {
            calls.add(new DltCall(sourceTopic, key, value, reason));
        }
    }

    record RecordCall(String team, String topic, EventEnvelope<JsonNode> envelope, IngestionOutcome outcome) {}

    static class FakeIngestionRecorder implements IngestionRecorder {
        final List<RecordCall> calls = new ArrayList<>();

        @Override
        public void record(String team, String topic, EventEnvelope<JsonNode> envelope, IngestionOutcome outcome) {
            calls.add(new RecordCall(team, topic, envelope, outcome));
        }
    }

    @BeforeEach
    void setUp() {
        processedEventRegistry = new FakeProcessedEventRegistry();
        deadLetterPublisher = new FakeDeadLetterPublisher();
        ingestionRecorder = new FakeIngestionRecorder();
        recordedAnswers.clear();
        surveyParser = new SurveySubmittedParser(OBJECT_MAPPER);
        surveyIngestion = recordedAnswers::add;
        surveyIngestionProperties = new SurveyIngestionProperties();

        courseEventConsumer = new CourseEventConsumer(
                OBJECT_MAPPER, processedEventRegistry, deadLetterPublisher, ingestionRecorder,
                surveyParser, surveyIngestion, surveyIngestionProperties);
    }

    private ConsumerRecord<String, String> record(String key, String value) {
        return new ConsumerRecord<>(TOPIC, 0, 0L, key, value);
    }

    @Test
    @DisplayName("A ROSTER_UPDATED envelope is evaluated by the idempotency registry")
    void onCourseEvent_rosterUpdated_evaluatesIdempotency() {
        // GIVEN
        processedEventRegistry.shouldProcess = true;

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        assertThat(processedEventRegistry.calls)
                .contains("29d0e1f2-a3b4-4567-89cd-012345678901:ROSTER_UPDATED:" + TOPIC + ":" + CONSUMER_NAME);
    }

    @Test
    @DisplayName("A SURVEY_SUBMITTED envelope is accepted without throwing")
    void onCourseEvent_surveySubmitted_doesNotThrow() {
        // GIVEN
        processedEventRegistry.shouldProcess = true;

        // WHEN / THEN
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A duplicate eventId is discarded without throwing")
    void onCourseEvent_duplicateEventId_doesNotThrow() {
        // GIVEN
        processedEventRegistry.shouldProcess = false;

        // WHEN / THEN
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A malformed envelope is logged, sent to the DLT and never reaches the registry")
    void onCourseEvent_malformedEnvelope_doesNotReachTheRegistry() {
        // WHEN
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record(null, MALFORMED_ENVELOPE)))
                .doesNotThrowAnyException();

        // THEN
        assertThat(processedEventRegistry.calls).isEmpty();
        assertThat(deadLetterPublisher.calls).hasSize(1);
        assertThat(deadLetterPublisher.calls.getFirst().sourceTopic()).isEqualTo(TOPIC);
        assertThat(deadLetterPublisher.calls.getFirst().key()).isNull();
        assertThat(deadLetterPublisher.calls.getFirst().value()).isEqualTo(MALFORMED_ENVELOPE);
    }

    @Test
    @DisplayName("An envelope missing eventType is logged, sent to the DLT and never reaches the registry")
    void onCourseEvent_missingEventType_doesNotReachTheRegistry() {
        // WHEN
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record(null, MISSING_EVENT_TYPE)))
                .doesNotThrowAnyException();

        // THEN
        assertThat(processedEventRegistry.calls).isEmpty();
        assertThat(deadLetterPublisher.calls).hasSize(1);
        assertThat(deadLetterPublisher.calls.getFirst().sourceTopic()).isEqualTo(TOPIC);
        assertThat(deadLetterPublisher.calls.getFirst().key()).isNull();
        assertThat(deadLetterPublisher.calls.getFirst().value()).isEqualTo(MISSING_EVENT_TYPE);
    }

    @Test
    @DisplayName("An envelope missing eventId is logged, sent to the DLT and never reaches the registry")
    void onCourseEvent_missingEventId_doesNotReachTheRegistry() {
        // WHEN
        assertThatCode(() -> courseEventConsumer.onCourseEvent(record(null, MISSING_EVENT_ID)))
                .doesNotThrowAnyException();

        // THEN
        assertThat(processedEventRegistry.calls).isEmpty();
        assertThat(deadLetterPublisher.calls).hasSize(1);
        assertThat(deadLetterPublisher.calls.getFirst().sourceTopic()).isEqualTo(TOPIC);
        assertThat(deadLetterPublisher.calls.getFirst().key()).isNull();
        assertThat(deadLetterPublisher.calls.getFirst().value()).isEqualTo(MISSING_EVENT_ID);
    }

    @Test
    @DisplayName("A valid event is never sent to the DLT")
    void onCourseEvent_validEvent_neverSendsToDlt() {
        // GIVEN
        processedEventRegistry.shouldProcess = true;

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        assertThat(deadLetterPublisher.calls).isEmpty();
    }

    @Test
    @DisplayName("A new courses.events event is recorded as processed for T02")
    void onCourseEvent_newEvent_recordsProcessed() {
        // GIVEN
        processedEventRegistry.shouldProcess = true;

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        assertThat(ingestionRecorder.calls).hasSize(1);
        assertThat(ingestionRecorder.calls.getFirst().team()).isEqualTo("T02");
        assertThat(ingestionRecorder.calls.getFirst().topic()).isEqualTo(TOPIC);
        assertThat(ingestionRecorder.calls.getFirst().outcome()).isEqualTo(IngestionOutcome.PROCESSED);
    }

    @Test
    @DisplayName("A duplicate eventId is recorded as duplicate and never as processed")
    void onCourseEvent_duplicateEventId_recordsDuplicate() {
        // GIVEN
        processedEventRegistry.shouldProcess = false;

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        assertThat(ingestionRecorder.calls).hasSize(1);
        assertThat(ingestionRecorder.calls.getFirst().team()).isEqualTo("T02");
        assertThat(ingestionRecorder.calls.getFirst().topic()).isEqualTo(TOPIC);
        assertThat(ingestionRecorder.calls.getFirst().outcome()).isEqualTo(IngestionOutcome.DUPLICATE);
    }

    @Test
    @DisplayName("A malformed envelope is recorded as dead-lettered without an envelope")
    void onCourseEvent_malformedEnvelope_recordsDeadLettered() {
        // WHEN
        courseEventConsumer.onCourseEvent(record(null, MALFORMED_ENVELOPE));

        // THEN
        assertThat(ingestionRecorder.calls).hasSize(1);
        assertThat(ingestionRecorder.calls.getFirst().team()).isEqualTo("T02");
        assertThat(ingestionRecorder.calls.getFirst().topic()).isEqualTo(TOPIC);
        assertThat(ingestionRecorder.calls.getFirst().envelope()).isNull();
        assertThat(ingestionRecorder.calls.getFirst().outcome()).isEqualTo(IngestionOutcome.DEAD_LETTERED);
    }

    @Test
    @DisplayName("An envelope missing eventType is recorded as dead-lettered")
    void onCourseEvent_missingEventType_recordsDeadLettered() {
        // WHEN
        courseEventConsumer.onCourseEvent(record(null, MISSING_EVENT_TYPE));

        // THEN
        assertThat(ingestionRecorder.calls).hasSize(1);
        assertThat(ingestionRecorder.calls.getFirst().outcome()).isEqualTo(IngestionOutcome.DEAD_LETTERED);
    }

    @Test
    @DisplayName("An envelope missing eventId is recorded as dead-lettered")
    void onCourseEvent_missingEventId_recordsDeadLettered() {
        // WHEN
        courseEventConsumer.onCourseEvent(record(null, MISSING_EVENT_ID));

        // THEN
        assertThat(ingestionRecorder.calls).hasSize(1);
        assertThat(ingestionRecorder.calls.getFirst().outcome()).isEqualTo(IngestionOutcome.DEAD_LETTERED);
    }

    @Test
    @DisplayName("A malformed envelope keeps the Kafka key when it is forwarded to the DLT")
    void onCourseEvent_malformedEnvelopeWithKey_keepsTheKeyOnDlt() {
        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", MALFORMED_ENVELOPE));

        // THEN
        assertThat(deadLetterPublisher.calls).hasSize(1);
        assertThat(deadLetterPublisher.calls.getFirst().key()).isEqualTo("cur-2026-2w2");
        assertThat(processedEventRegistry.calls).isEmpty();
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED when survey ingestion flag is disabled does not record answer")
    void onCourseEvent_surveySubmitted_whenFlagDisabled_doesNotRecordAnswer() {
        // GIVEN
        surveyIngestionProperties.setT02SurveyEnabled(false);
        processedEventRegistry.shouldProcess = true;
        String surveyEnvelope = "{\"event_id\":\"5a1b2c3d-0005-4a5b-8c6d-000000000005\",\"event_type\":\"SURVEY_SUBMITTED\","
                + "\"payload\":{\"course_id\":\"cur-1\",\"dimension\":\"COURSE\",\"stars\":5}}";

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-1", surveyEnvelope));

        // THEN
        assertEquals(0, recordedAnswers.size());
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED when survey ingestion flag is enabled and payload valid records answer")
    void onCourseEvent_surveySubmitted_whenFlagEnabledAndPayloadValid_recordsAnswer() {
        // GIVEN
        surveyIngestionProperties.setT02SurveyEnabled(true);
        processedEventRegistry.shouldProcess = true;
        String surveyEnvelope = "{\"event_id\":\"5a1b2c3d-0005-4a5b-8c6d-000000000006\",\"event_type\":\"SURVEY_SUBMITTED\","
                + "\"payload\":{\"course_id\":\"cur-1\",\"dimension\":\"COURSE\",\"stars\":4}}";

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-1", surveyEnvelope));

        // THEN
        assertEquals(1, recordedAnswers.size());
        SurveySubmittedParser.SurveyAnswered ans = recordedAnswers.getFirst();
        assertEquals("cur-1", ans.courseId());
        assertEquals(SurveyDimension.COURSE, ans.dimension());
        assertEquals(4, ans.stars());
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED when survey ingestion flag is enabled but payload is unusable does not record")
    void onCourseEvent_surveySubmitted_whenFlagEnabledAndPayloadInvalid_doesNotRecord() {
        // GIVEN
        surveyIngestionProperties.setT02SurveyEnabled(true);
        processedEventRegistry.shouldProcess = true;
        String invalidPayloadEnvelope = "{\"event_id\":\"5a1b2c3d-0005-4a5b-8c6d-000000000007\",\"event_type\":\"SURVEY_SUBMITTED\","
                + "\"payload\":{\"course_id\":\"\",\"dimension\":\"INVALID\"}}";

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-1", invalidPayloadEnvelope));

        // THEN
        assertEquals(0, recordedAnswers.size());
    }
}
