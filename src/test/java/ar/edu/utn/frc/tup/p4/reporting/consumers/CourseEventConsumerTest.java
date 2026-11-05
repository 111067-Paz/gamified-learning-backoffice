package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.reporting.configs.SurveyIngestionProperties;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionFailureReason;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionOutcome;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionRecorder;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.CohortArchived;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.CohortArchivedParseResult;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.CohortArchivedParser;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.CohortOutcomeIngestionService;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyAnswered;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyIngestionService;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveySubmittedParser;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveySummaryClosed;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveySummaryClosedParser;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.NpsCounts;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.SurveyCsatCounts;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.UUID;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
class CourseEventConsumerTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final String TOPIC = "courses.events";
    private static final String CONSUMER_NAME = "courses-lifecycle-consumer";
    private static final String ROSTER_UPDATED_ENVELOPE = "{"
            + "\"event_id\":\"29d0e1f2-a3b4-4567-89cd-012345678901\",\"event_type\":\"ROSTER_UPDATED\","
            + "\"event_version\":1,\"timestamp\":\"2026-09-19T15:25:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"payload\":{\"course_id\":\"cur-2026-2w2\",\"action\":\"ENROLL\",\"student_id\":\"alu-9843\"}}";
    private static final String SURVEY_SUMMARY_CLOSED_ENVELOPE = "{"
            + "\"event_id\":\"5c2d3e4f-b5a6-4789-91ef-234567890123\",\"event_type\":\"SURVEY_SUMMARY_CLOSED\","
            + "\"event_version\":1,\"timestamp\":\"2026-12-01T03:00:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"organization_id\":\"00000000-0000-0000-0000-000000000001\","
            + "\"payload\":{\"course_id\":\"cur-2026-2w2\",\"eligible_students\":40,\"submissions\":31,"
            + "\"csat\":{\"distribution\":{\"1\":1,\"2\":2,\"3\":5,\"4\":12,\"5\":8},\"abstentions\":3},"
            + "\"nps\":{\"distribution\":{\"1\":0,\"2\":0,\"3\":1,\"4\":0,\"5\":1,\"6\":4,\"7\":4,\"8\":6,\"9\":8,\"10\":7}}}}";
    private static final String COHORT_ARCHIVED_ENVELOPE = "{"
            + "\"event_id\":\"6d3e4f50-c6b7-4890-a2f0-345678901234\",\"event_type\":\"COURSE_COHORT_ARCHIVED\","
            + "\"event_version\":1,\"timestamp\":\"2026-12-01T03:00:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"organization_id\":\"00000000-0000-0000-0000-000000000001\","
            + "\"payload\":{\"course_cohort_id\":\"cur-2026-2w2\",\"course_base_id\":\"base-1\","
            + "\"user_ids\":[],\"archived_at\":\"2026-12-01T03:00:00Z\","
            + "\"final_academic_status_counts\":{\"PROMOTED\":20,\"DROPPED_OUT\":1},\"validated_enrollments\":21}}";
    private static final String SURVEY_SUBMITTED_ENVELOPE = "{"
            + "\"event_id\":\"3ae1f2a3-b4c5-4678-90de-123456789012\",\"event_type\":\"SURVEY_SUBMITTED\","
            + "\"event_version\":1,\"timestamp\":\"2026-09-19T15:30:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"payload\":{\"course_id\":\"cur-2026-2w2\",\"dimension\":\"COURSE\",\"stars\":5}}";
    private static final String CATALOG_ENVELOPE = "{"
            + "\"event_id\":\"5c2f3a4b-c5d6-4789-a1ef-234567890123\",\"event_type\":\"PARAMETER_CATALOG_DECLARED\","
            + "\"event_version\":1,\"timestamp\":\"2026-10-23T12:00:00Z\",\"producer\":\"tema-02-cursos\","
            + "\"payload\":{\"owner_microservice\":\"T02_COURSES\",\"catalog_version\":1,\"parameters\":[]}}";
    private static final String MALFORMED_ENVELOPE = "{ not a json }";
    private static final String MISSING_EVENT_TYPE = "{\"event_id\":\"4b1e2c3d-0004-4a5b-8c6d-000000000004\",\"payload\":{}}";
    private static final String MISSING_EVENT_ID = "{\"event_type\":\"ROSTER_UPDATED\",\"payload\":{}}";

    @Mock
    private ProcessedEventRegistry processedEventRegistry;

    @Mock
    private KafkaOrganizationResolver organizationResolver;

    @Mock
    private CourseOrganizationGuard courseOrganizationGuard;

    @Mock
    private DeadLetterPublisher deadLetterPublisher;

    @Mock
    private IngestionRecorder ingestionRecorder;

    @Mock
    private SurveySubmittedParser surveyParser;

    @Mock
    private SurveySummaryClosedParser surveySummaryClosedParser;

    @Mock
    private CohortArchivedParser cohortArchivedParser;

    @Mock
    private CohortOutcomeIngestionService cohortOutcomeIngestion;


    @Mock
    private SurveyIngestionService surveyIngestion;

    @Mock
    private SurveyIngestionProperties surveyIngestionProperties;

    private CourseEventConsumer courseEventConsumer;

    @BeforeEach
    void setUp() {
        lenient().when(organizationResolver.resolve(any(), any()))
                .thenReturn(TestOrganizations.ORGANIZATION_ID);
        lenient().when(courseOrganizationGuard.registerCourse(anyString(), any(UUID.class))).thenReturn(true);
        courseEventConsumer = new CourseEventConsumer(
                OBJECT_MAPPER, organizationResolver, courseOrganizationGuard, processedEventRegistry,
                deadLetterPublisher, ingestionRecorder, surveyParser, surveySummaryClosedParser, surveyIngestion,
                cohortArchivedParser, cohortOutcomeIngestion, surveyIngestionProperties);
    }

    private ConsumerRecord<String, String> record(String key, String value) {
        return new ConsumerRecord<>(TOPIC, 0, 0L, key, value);
    }

    @Test
    @DisplayName("A ROSTER_UPDATED envelope is evaluated by the idempotency registry")
    void onCourseEvent_rosterUpdated_evaluatesIdempotency() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString())).thenReturn(true);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        verify(processedEventRegistry)
                .shouldProcess(TestOrganizations.ORGANIZATION_ID,
                        "29d0e1f2-a3b4-4567-89cd-012345678901", "ROSTER_UPDATED", TOPIC, CONSUMER_NAME);
    }

    @Test
    @DisplayName("A SURVEY_SUBMITTED envelope is accepted without throwing")
    void onCourseEvent_surveySubmitted_doesNotThrow() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        SurveyAnswered answered = new SurveyAnswered("cur-2026-2w2", SurveyDimension.COURSE, 5, false);
        when(surveyParser.parse(any())).thenReturn(Optional.of(answered));
        ConsumerRecord<String, String> eventRecord = record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE);

        // WHEN / THEN
        assertThatCode(() -> courseEventConsumer.onCourseEvent(eventRecord))
                .doesNotThrowAnyException();
        verify(processedEventRegistry).shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("A duplicate eventId is discarded without throwing")
    void onCourseEvent_duplicateEventId_doesNotThrow() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(false);
        ConsumerRecord<String, String> duplicateRecord = record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE);

        // WHEN / THEN
        assertThatCode(() -> courseEventConsumer.onCourseEvent(duplicateRecord))
                .doesNotThrowAnyException();
        verify(processedEventRegistry).shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("A malformed envelope is logged, sent to the DLT and never reaches the registry")
    void onCourseEvent_malformedEnvelope_doesNotReachTheRegistry() {
        // GIVEN
        ConsumerRecord<String, String> malformedRecord = record(null, MALFORMED_ENVELOPE);

        // WHEN
        courseEventConsumer.onCourseEvent(malformedRecord);

        // THEN
        verifyNoInteractions(processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq((String) null), eq(MALFORMED_ENVELOPE), anyString());
    }

    @Test
    @DisplayName("An envelope missing eventType is logged, sent to the DLT and never reaches the registry")
    void onCourseEvent_missingEventType_doesNotReachTheRegistry() {
        // GIVEN
        ConsumerRecord<String, String> missingTypeRecord = record(null, MISSING_EVENT_TYPE);

        // WHEN
        courseEventConsumer.onCourseEvent(missingTypeRecord);

        // THEN
        verifyNoInteractions(processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq((String) null), eq(MISSING_EVENT_TYPE), anyString());
    }

    @Test
    @DisplayName("An envelope missing eventId is logged, sent to the DLT and never reaches the registry")
    void onCourseEvent_missingEventId_doesNotReachTheRegistry() {
        // GIVEN
        ConsumerRecord<String, String> missingIdRecord = record(null, MISSING_EVENT_ID);

        // WHEN
        courseEventConsumer.onCourseEvent(missingIdRecord);

        // THEN
        verifyNoInteractions(processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq((String) null), eq(MISSING_EVENT_ID), anyString());
    }

    @Test
    @DisplayName("A valid event is never sent to the DLT")
    void onCourseEvent_validEvent_neverSendsToDlt() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        verify(deadLetterPublisher, never()).publish(anyString(), any(), anyString(), anyString());
    }

    @Test
    @DisplayName("A new courses.events event is recorded as processed for T02")
    void onCourseEvent_newEvent_recordsProcessed() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString())).thenReturn(true);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("A course event that conflicts with its recorded organization goes to the DLT")
    void onCourseEvent_crossOrganization_deadLettersWithoutDeduplication() {
        // GIVEN
        UUID organizationB = UUID.fromString("20000000-0000-4000-8000-000000000002");
        when(organizationResolver.resolve(any(), any())).thenReturn(organizationB);
        when(courseOrganizationGuard.registerCourse("cur-2026-2w2", organizationB)).thenReturn(false);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(ROSTER_UPDATED_ENVELOPE), anyString());
        verifyNoInteractions(processedEventRegistry);
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && report.reason() == IngestionFailureReason.ORGANIZATION_MISMATCH && report.deadLettered()
                && report.organizationId() == null));
    }

    @Test
    @DisplayName("A duplicate eventId is recorded as duplicate and never as processed")
    void onCourseEvent_duplicateEventId_recordsDuplicate() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString())).thenReturn(false);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.DUPLICATE));
        verify(ingestionRecorder, never()).record(anyString(), anyString(), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("A malformed envelope is recorded as dead-lettered without an envelope")
    void onCourseEvent_malformedEnvelope_recordsDeadLettered() {
        // GIVEN
        ConsumerRecord<String, String> malformedRecord = record(null, MALFORMED_ENVELOPE);

        // WHEN
        courseEventConsumer.onCourseEvent(malformedRecord);

        // THEN
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && TOPIC.equals(report.topic()) && report.deadLettered()
                && report.reason() == IngestionFailureReason.MALFORMED_ENVELOPE));
    }

    @Test
    @DisplayName("An envelope missing eventType is recorded as dead-lettered")
    void onCourseEvent_missingEventType_recordsDeadLettered() {
        // GIVEN
        ConsumerRecord<String, String> missingTypeRecord = record(null, MISSING_EVENT_TYPE);

        // WHEN
        courseEventConsumer.onCourseEvent(missingTypeRecord);

        // THEN
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && TOPIC.equals(report.topic()) && report.deadLettered()
                && report.reason() == IngestionFailureReason.MISSING_IDENTIFIERS));
    }

    @Test
    @DisplayName("An envelope missing eventId is recorded as dead-lettered")
    void onCourseEvent_missingEventId_recordsDeadLettered() {
        // GIVEN
        ConsumerRecord<String, String> missingIdRecord = record(null, MISSING_EVENT_ID);

        // WHEN
        courseEventConsumer.onCourseEvent(missingIdRecord);

        // THEN
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && TOPIC.equals(report.topic()) && report.deadLettered()
                && report.reason() == IngestionFailureReason.MISSING_IDENTIFIERS));
    }

    @Test
    @DisplayName("A malformed envelope keeps the Kafka key when it is forwarded to the DLT")
    void onCourseEvent_malformedEnvelopeWithKey_keepsTheKeyOnDlt() {
        // GIVEN
        ConsumerRecord<String, String> malformedRecord = record("cur-2026-2w2", MALFORMED_ENVELOPE);

        // WHEN
        courseEventConsumer.onCourseEvent(malformedRecord);

        // THEN
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(MALFORMED_ENVELOPE), anyString());
        verifyNoInteractions(processedEventRegistry);
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED with feature disabled is not parsed, not ingested, not registered and not counted")
    void onCourseEvent_surveySubmitted_whenDisabled_ignoresSurvey() {
        // GIVEN
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(false);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE));

        // THEN
        verifyNoInteractions(surveyParser, surveyIngestion, processedEventRegistry, ingestionRecorder);
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED with feature enabled and valid payload parses and records survey")
    void onCourseEvent_surveySubmitted_whenEnabledAndValid_recordsSurvey() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        SurveyAnswered answered = new SurveyAnswered("cur-2026-2w2", SurveyDimension.COURSE, 5, false);
        when(surveyParser.parse(any())).thenReturn(Optional.of(answered));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE));

        // THEN
        verify(surveyParser).parse(any());
        verify(surveyIngestion).record(answered.withOrganizationId(TestOrganizations.ORGANIZATION_ID));
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED whose payload names another course than the record key routes to DLT without registering idempotency")
    void onCourseEvent_surveySubmitted_whenPayloadCourseDiffersFromKey_routesToDlt() {
        // GIVEN a survey that names a course the record key (the one checked against the organization) is not
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        SurveyAnswered foreign = new SurveyAnswered("cur-of-another-organization", SurveyDimension.COURSE, 5, false);
        when(surveyParser.parse(any())).thenReturn(Optional.of(foreign));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE));

        // THEN nothing is ingested and the event goes to the DLT without calling idempotency registry
        verifyNoInteractions(surveyIngestion, processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(SURVEY_SUBMITTED_ENVELOPE), anyString());
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && report.reason() == IngestionFailureReason.ORGANIZATION_MISMATCH && report.organizationId() == null));
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED with feature enabled but invalid payload routes to DLT without registering idempotency")
    void onCourseEvent_surveySubmitted_whenEnabledAndInvalid_routesToDlt() {
        // GIVEN
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        when(surveyParser.parse(any())).thenReturn(Optional.empty());

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE));

        // THEN
        verify(surveyParser).parse(any());
        verifyNoInteractions(surveyIngestion, processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(SURVEY_SUBMITTED_ENVELOPE), anyString());
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && TOPIC.equals(report.topic()) && report.deadLettered()
                && report.reason() == IngestionFailureReason.INVALID_PAYLOAD));
    }

    @Test
    @DisplayName("SURVEY_SUBMITTED with valid payload but duplicate eventId records duplicate and skips ingestion")
    void onCourseEvent_surveySubmitted_whenDuplicate_recordsDuplicate() {
        // GIVEN
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        SurveyAnswered answered = new SurveyAnswered("cur-2026-2w2", SurveyDimension.COURSE, 5, false);
        when(surveyParser.parse(any())).thenReturn(Optional.of(answered));
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(false);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUBMITTED_ENVELOPE));

        // THEN
        verify(surveyParser).parse(any());
        verifyNoInteractions(surveyIngestion);
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.DUPLICATE));
        verify(ingestionRecorder, never()).record(anyString(), anyString(), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("A catalog declaration keyed by the microservice is skipped before the registry and the counters")
    void onCourseEvent_catalogDeclaration_isSkippedBeforeAnyIngestionWork() {
        // GIVEN
        ConsumerRecord<String, String> catalogRecord = record("T02_COURSES", CATALOG_ENVELOPE);

        // WHEN
        courseEventConsumer.onCourseEvent(catalogRecord);

        // THEN
        verifyNoInteractions(processedEventRegistry, ingestionRecorder, deadLetterPublisher);
    }

    @Test
    @DisplayName("A catalog declaration without organization is skipped before the organization is resolved")
    void onCourseEvent_catalogDeclaration_isSkippedWithoutResolvingOrganization() {
        // GIVEN
        ConsumerRecord<String, String> catalogRecord = record("T02_COURSES", CATALOG_ENVELOPE);

        // WHEN
        courseEventConsumer.onCourseEvent(catalogRecord);

        // THEN
        verifyNoInteractions(organizationResolver);
    }

    @Test
    @DisplayName("A rejected organization context goes to the DLT with the real cause")
    void onCourseEvent_organizationRejected_deadLettersWithCause() {
        // GIVEN
        when(organizationResolver.resolve(any(), any()))
                .thenThrow(new IllegalArgumentException("Event organization is unknown or suspended"));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(ROSTER_UPDATED_ENVELOPE),
                eq("event organization does not match its trusted context: "
                        + "Event organization is unknown or suspended"));
        verifyNoInteractions(processedEventRegistry);
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED with valid payload parses and records closed survey (contract §7.1)")
    void onCourseEvent_surveySummaryClosed_whenValid_recordsClosed() {
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);
        SurveySummaryClosed closed = new SurveySummaryClosed(
                "cur-2026-2w2", TestOrganizations.ORGANIZATION_ID, 40, 31,
                new SurveyCsatCounts(1, 2, 5, 12, 8, 3),
                new NpsCounts(0, 0, 1, 0, 1, 4, 4, 6, 8, 7));
        when(surveySummaryClosedParser.parse(any())).thenReturn(Optional.of(closed));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUMMARY_CLOSED_ENVELOPE));

        // THEN
        verify(surveySummaryClosedParser).parse(any());
        verify(surveyIngestion).recordClosed(closed);
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED with privacy violation or unparseable payload routes to DLT without registering idempotency (rule A7)")
    void onCourseEvent_surveySummaryClosed_whenPrivacyViolationOrUnparseable_routesToDlt() {
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        // GIVEN
        when(surveySummaryClosedParser.parse(any())).thenReturn(Optional.empty());

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUMMARY_CLOSED_ENVELOPE));

        // THEN
        verify(surveySummaryClosedParser).parse(any());
        verifyNoInteractions(surveyIngestion, processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(SURVEY_SUMMARY_CLOSED_ENVELOPE), anyString());
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && report.reason() == IngestionFailureReason.INVALID_PAYLOAD));
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED whose payload names another course than the record key routes to DLT without registering idempotency")
    void onCourseEvent_surveySummaryClosed_whenPayloadCourseDiffersFromKey_routesToDlt() {
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        // GIVEN a closed survey for a course the record key (the one checked against the organization) is not
        SurveySummaryClosed foreign = new SurveySummaryClosed(
                "cur-of-another-organization", TestOrganizations.ORGANIZATION_ID, 40, 31,
                new SurveyCsatCounts(1, 2, 5, 12, 8, 3),
                new NpsCounts(0, 0, 1, 0, 1, 4, 4, 6, 8, 7));
        when(surveySummaryClosedParser.parse(any())).thenReturn(Optional.of(foreign));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUMMARY_CLOSED_ENVELOPE));

        // THEN nothing is ingested and the event goes to the DLT without calling idempotency registry
        verifyNoInteractions(surveyIngestion, processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(SURVEY_SUMMARY_CLOSED_ENVELOPE), anyString());
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && report.reason() == IngestionFailureReason.ORGANIZATION_MISMATCH && report.organizationId() == null));
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED with valid payload but duplicate eventId records duplicate and skips ingestion")
    void onCourseEvent_surveySummaryClosed_whenDuplicate_recordsDuplicate() {
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        // GIVEN
        SurveySummaryClosed closed = new SurveySummaryClosed(
                "cur-2026-2w2", TestOrganizations.ORGANIZATION_ID, 40, 31,
                new SurveyCsatCounts(1, 2, 5, 12, 8, 3),
                new NpsCounts(0, 0, 1, 0, 1, 4, 4, 6, 8, 7));
        when(surveySummaryClosedParser.parse(any())).thenReturn(Optional.of(closed));
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(false);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUMMARY_CLOSED_ENVELOPE));

        // THEN
        verify(surveySummaryClosedParser).parse(any());
        verifyNoInteractions(surveyIngestion);
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.DUPLICATE));
        verify(ingestionRecorder, never()).record(anyString(), anyString(), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED is ignored while reporting.ingestion.t02-survey-enabled is off")
    void onCourseEvent_surveySummaryClosed_whenFlagOff_isIgnored() {
        // GIVEN
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(false);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUMMARY_CLOSED_ENVELOPE));

        // THEN
        verifyNoInteractions(surveySummaryClosedParser, surveyIngestion, deadLetterPublisher, ingestionRecorder);
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED ignored with the flag off is not registered nor counted, so its replay is accepted")
    void onCourseEvent_surveySummaryClosed_flagOffThenOn_theReplayIsIngested() {
        // GIVEN: the same event arrives twice, first with the flag off and then with it on
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(false, true);
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);
        SurveySummaryClosed closed = new SurveySummaryClosed(
                "cur-2026-2w2", TestOrganizations.ORGANIZATION_ID, 40, 31,
                new SurveyCsatCounts(1, 2, 5, 12, 8, 3), null);
        when(surveySummaryClosedParser.parse(any())).thenReturn(Optional.of(closed));
        ConsumerRecord<String, String> eventRecord = record("cur-2026-2w2", SURVEY_SUMMARY_CLOSED_ENVELOPE);

        // WHEN
        courseEventConsumer.onCourseEvent(eventRecord);
        courseEventConsumer.onCourseEvent(eventRecord);

        // THEN: only the second delivery reached the registry, the ingestion and the monitor
        verify(processedEventRegistry, times(1))
                .shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString());
        verify(surveyIngestion, times(1)).recordClosed(any());
        verify(ingestionRecorder, times(1)).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("A course event that is not a survey goes through the registry whatever the survey flag says")
    void onCourseEvent_rosterUpdated_withTheSurveyFlagOff_stillGoesThroughTheRegistry() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", ROSTER_UPDATED_ENVELOPE));

        // THEN
        verify(processedEventRegistry).shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString());
        verifyNoInteractions(surveyIngestionProperties);
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED with duplicate eventId is discarded (rule A12)")
    void onCourseEvent_surveySummaryClosed_duplicateEventId_discards() {
        // GIVEN: the ingestion is on, so the event reaches the registry
        when(surveyIngestionProperties.isT02SurveyEnabled()).thenReturn(true);
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(false);
        SurveySummaryClosed closed = new SurveySummaryClosed(
                "cur-2026-2w2", TestOrganizations.ORGANIZATION_ID, 40, 31,
                new SurveyCsatCounts(1, 2, 5, 12, 8, 3),
                new NpsCounts(0, 0, 1, 0, 1, 4, 4, 6, 8, 7));
        when(surveySummaryClosedParser.parse(any())).thenReturn(Optional.of(closed));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", SURVEY_SUMMARY_CLOSED_ENVELOPE));

        // THEN
        verify(surveySummaryClosedParser).parse(any());
        verifyNoInteractions(surveyIngestion);
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.DUPLICATE));
    }

    @Test
    @DisplayName("SURVEY_SUMMARY_CLOSED without Kafka key routes to DLT (rule A11)")
    void onCourseEvent_surveySummaryClosed_withoutKey_routesToDlt() {
        // GIVEN
        ConsumerRecord<String, String> consumerRecord = record(null, SURVEY_SUMMARY_CLOSED_ENVELOPE);

        // WHEN
        courseEventConsumer.onCourseEvent(consumerRecord);

        // THEN
        verify(deadLetterPublisher).publish(eq(TOPIC), isNull(), eq(SURVEY_SUMMARY_CLOSED_ENVELOPE), anyString());
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && report.reason() == IngestionFailureReason.ORGANIZATION_MISMATCH));
    }

    private static CohortArchived cohort(String courseId) {
        return new CohortArchived(courseId, null, 21, Map.of("PROMOTED", 20, "DROPPED_OUT", 1));
    }

    @Test
    @DisplayName("COURSE_COHORT_ARCHIVED is ignored without registering it while its flag is off")
    void onCourseEvent_cohortArchived_whenFlagOff_isIgnored() {
        // GIVEN the flag is off (a mock answers false)
        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", COHORT_ARCHIVED_ENVELOPE));

        // THEN neither the registry, the counters nor the parser see the event, so a replay is not a duplicate
        verifyNoInteractions(cohortArchivedParser, cohortOutcomeIngestion, processedEventRegistry, ingestionRecorder);
    }

    @Test
    @DisplayName("COURSE_COHORT_ARCHIVED with counts stores them for the organization of the envelope")
    void onCourseEvent_cohortArchived_whenValid_storesTheCounts() {
        when(surveyIngestionProperties.isT02CohortArchivedEnabled()).thenReturn(true);
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);
        when(cohortArchivedParser.parse(any()))
                .thenReturn(CohortArchivedParseResult.withCounts(cohort("cur-2026-2w2")));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", COHORT_ARCHIVED_ENVELOPE));

        // THEN
        verify(cohortOutcomeIngestion).record(cohort("cur-2026-2w2").withOrganizationId(TestOrganizations.ORGANIZATION_ID));
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("COURSE_COHORT_ARCHIVED from a Courses version without counts is registered and counted but stores nothing")
    void onCourseEvent_cohortArchived_whenWithoutCounts_storesNothing() {
        when(surveyIngestionProperties.isT02CohortArchivedEnabled()).thenReturn(true);
        // GIVEN
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);
        when(cohortArchivedParser.parse(any())).thenReturn(CohortArchivedParseResult.withoutCounts());

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", COHORT_ARCHIVED_ENVELOPE));

        // THEN
        verifyNoInteractions(cohortOutcomeIngestion);
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.PROCESSED));
    }

    @Test
    @DisplayName("COURSE_COHORT_ARCHIVED with a malformed payload routes to DLT without registering idempotency")
    void onCourseEvent_cohortArchived_whenInvalid_routesToDlt() {
        when(surveyIngestionProperties.isT02CohortArchivedEnabled()).thenReturn(true);
        // GIVEN
        when(cohortArchivedParser.parse(any()))
                .thenReturn(CohortArchivedParseResult.invalid("counts add up to 5 but validated_enrollments is 6"));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", COHORT_ARCHIVED_ENVELOPE));

        // THEN a corrected event can still be processed: its eventId was not reserved
        verifyNoInteractions(cohortOutcomeIngestion, processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(COHORT_ARCHIVED_ENVELOPE), anyString());
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && report.reason() == IngestionFailureReason.INVALID_PAYLOAD));
    }

    @Test
    @DisplayName("COURSE_COHORT_ARCHIVED whose payload names another cohort than the record key routes to DLT")
    void onCourseEvent_cohortArchived_whenPayloadCohortDiffersFromKey_routesToDlt() {
        when(surveyIngestionProperties.isT02CohortArchivedEnabled()).thenReturn(true);
        // GIVEN counts for a cohort the record key (the one checked against the organization) is not
        when(cohortArchivedParser.parse(any()))
                .thenReturn(CohortArchivedParseResult.withCounts(cohort("cur-of-another-organization")));

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", COHORT_ARCHIVED_ENVELOPE));

        // THEN
        verifyNoInteractions(cohortOutcomeIngestion, processedEventRegistry);
        verify(deadLetterPublisher).publish(eq(TOPIC), eq("cur-2026-2w2"), eq(COHORT_ARCHIVED_ENVELOPE), anyString());
        verify(ingestionRecorder).recordFailure(argThat(report -> "T02".equals(report.sourceTeam())
                && report.reason() == IngestionFailureReason.ORGANIZATION_MISMATCH && report.organizationId() == null));
    }

    @Test
    @DisplayName("COURSE_COHORT_ARCHIVED with a duplicate eventId records the duplicate and stores nothing")
    void onCourseEvent_cohortArchived_whenDuplicate_recordsDuplicate() {
        when(surveyIngestionProperties.isT02CohortArchivedEnabled()).thenReturn(true);
        // GIVEN
        when(cohortArchivedParser.parse(any()))
                .thenReturn(CohortArchivedParseResult.withCounts(cohort("cur-2026-2w2")));
        when(processedEventRegistry.shouldProcess(any(UUID.class), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(false);

        // WHEN
        courseEventConsumer.onCourseEvent(record("cur-2026-2w2", COHORT_ARCHIVED_ENVELOPE));

        // THEN
        verifyNoInteractions(cohortOutcomeIngestion);
        verify(ingestionRecorder).record(eq("T02"), eq(TOPIC), any(), eq(IngestionOutcome.DUPLICATE));
        verify(ingestionRecorder, never()).record(anyString(), anyString(), any(), eq(IngestionOutcome.PROCESSED));
    }
}
