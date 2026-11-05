package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.common.events.PlatformEventTypes;
import ar.edu.utn.frc.tup.p4.reporting.configs.SurveyIngestionProperties;
import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionFailureReason;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionFailureDiagnostics;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionFailureReport;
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
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;

/**
 * Consumer of {@code courses.events} (T02), US-08 T2a/T3/T4 and contract §7.1.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CourseEventConsumer {

    /** Event type for survey submission. */
    private static final String SURVEY_SUBMITTED_EVENT_TYPE = "SURVEY_SUBMITTED";

    /** Event type for survey summary closed upon cohort closure (contract §7.1). */
    private static final String SURVEY_SUMMARY_CLOSED_EVENT_TYPE = "SURVEY_SUMMARY_CLOSED";

    /** Event type of an archived cohort, with its final status counts. */
    private static final String COHORT_ARCHIVED_EVENT_TYPE =
            "COURSE_COHORT_ARCHIVED";

    /** Why a COURSE_COHORT_ARCHIVED payload is dead-lettered by its key. */
    private static final String KEY_MISMATCH =
            "COURSE_COHORT_ARCHIVED cohort does not match the record key";

    /** Log line of an event the registry already knew. */
    private static final String DUPLICATE_LOG =
            "Discarded duplicate courses.events eventId={}";

    /** Log line of an event that is going to be processed. */
    private static final String RECEIVED_LOG =
            "Received courses.events eventType={} eventId={} eventVersion={}";

    /** Logical consumer name recorded in the idempotency registry. */
    static final String CONSUMER_NAME = "courses-lifecycle-consumer";

    /** Source team code recorded in the ingestion counters (courses). */
    static final String SOURCE_TEAM = "T02";

    /** Producer identifiers published by current and legacy Courses contracts. */
    private static final Set<String> COURSE_PRODUCERS = Set.of(
            "tema-02-cursos", "tema-02-cursos-matricula");

    /** Envelope shape, payload left as {@link JsonNode} (schema unconfirmed). */
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() { };

    /** JSON mapper used to parse the typed envelope. */
    private final ObjectMapper objectMapper;

    /** Resolves the event organization from the envelope and Kafka metadata. */
    private final KafkaOrganizationResolver organizationResolver;

    /** Rejects course identifiers that were already attributed to another organization. */
    private final CourseOrganizationGuard courseOrganizationGuard;

    /** Idempotency registry used to discard duplicate events (US-08 T3). */
    private final ProcessedEventRegistry processedEventRegistry;

    /** Dead Letter Topic publisher for malformed events (US-08 T4). */
    private final DeadLetterPublisher deadLetterPublisher;

    /** Accepted events and per-team counters of the ingestion monitor. */
    private final IngestionRecorder ingestionRecorder;

    /** Parser of proposed survey payload. */
    private final SurveySubmittedParser surveyParser;

    /** Parser of closed survey summary payload. */
    private final SurveySummaryClosedParser surveySummaryClosedParser;

    /** Ingestion service for survey aggregate. */
    private final SurveyIngestionService surveyIngestion;

    /** Parser of the archived cohort payload (final academic status counts). */
    private final CohortArchivedParser cohortArchivedParser;

    /** Ingestion service for the final status counts of the cohorts. */
    private final CohortOutcomeIngestionService cohortOutcomeIngestion;

    /** Properties flags for T02 ingestion (surveys and archived cohorts). */
    private final SurveyIngestionProperties surveyIngestionProperties;

    // Same single transaction as ChallengeEventConsumer#onChallengeEvent.
    /**
     * Handles a raw Kafka record from {@code courses.events}.
     *
     * @param record the Kafka record (key = courseId, value = envelope)
     */
    @KafkaListener(
            topics = "${ingestion.topics.courses-events}",
            groupId = "${ingestion.consumer.group-id}")
    @Transactional
    public void onCourseEvent(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> envelope;
        try {
            envelope = objectMapper.readValue(record.value(), ENVELOPE_TYPE);
        } catch (JsonProcessingException e) {
            String diagnostic = IngestionFailureDiagnostics.describe(e);
            log.error("Malformed envelope on {} partition={} offset={}: {}",
                    record.topic(), record.partition(), record.offset(), diagnostic);
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "malformed envelope: " + e.getOriginalMessage());
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, null, null,
                    IngestionFailureReason.MALFORMED_ENVELOPE, diagnostic));
            return;
        }

        // A catalog declaration shares this topic but is not a course event: it
        // is a global event that travels without organization, so it is skipped
        // before the organization is resolved, deduplication and the counters.
        if (PlatformEventTypes.PARAMETER_CATALOG_DECLARED.equals(envelope.eventType())) {
            log.debug("Ignored catalog declaration on {} eventId={}", record.topic(), envelope.eventId());
            return;
        }

        try {
            envelope = envelope.withOrganizationId(organizationResolver.resolve(envelope, record));
        } catch (IllegalArgumentException exception) {
            log.error("Invalid organization context on {} partition={} offset={}: {}",
                    record.topic(), record.partition(), record.offset(), exception.getMessage());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "event organization does not match its trusted context: " + exception.getMessage());
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, null,
                    IngestionFailureReason.ORGANIZATION_MISMATCH, "event organization does not match its trusted context"));
            return;
        }

        String eventId = envelope.eventId() == null ? null : envelope.eventId().toString();
        String eventType = envelope.eventType();
        if (eventId == null || eventType == null) {
            log.error("Envelope without eventId/eventType on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "envelope without eventId/eventType");
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, envelope.organizationId(),
                    IngestionFailureReason.MISSING_IDENTIFIERS, null));
            return;
        }

        if (!COURSE_PRODUCERS.contains(envelope.producer()) || record.key() == null
                || !courseOrganizationGuard.registerCourse(record.key(), envelope.organizationId())) {
            log.error("Course event organization conflicts with its stored course ownership on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "course event organization does not match the stored course organization");
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, null, IngestionFailureReason.ORGANIZATION_MISMATCH,
                    "course event organization does not match the stored course organization"));
            return;
        }

        if (isSwitchedOff(eventType)) {
            // Nothing is stored while the flag is off, so the event is neither
            // registered nor counted: both stores are unique per event_id and
            // would reject its replay.
            log.debug("{} ignored: its ingestion flag is off", eventType);
            return;
        }

        if (COHORT_ARCHIVED_EVENT_TYPE.equals(eventType)) {
            handleCohortArchived(record, envelope, eventId);
            return;
        }
        if (SURVEY_SUMMARY_CLOSED_EVENT_TYPE.equals(eventType)) {
            handleSurveySummaryClosed(record, envelope, eventId);
            return;
        }
        if (SURVEY_SUBMITTED_EVENT_TYPE.equals(eventType)) {
            handleSurvey(record, envelope, eventId);
            return;
        }

        if (!processedEventRegistry.shouldProcess(envelope.organizationId(), eventId, eventType,
                record.topic(), CONSUMER_NAME)) {
            log.debug(DUPLICATE_LOG, eventId);
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DUPLICATE);
            return;
        }

        log.info(RECEIVED_LOG,
                eventType, eventId, envelope.eventVersion());
        ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.PROCESSED);
    }

    /**
     * Ingests the survey submission payload; the caller already checked the flag.
     * Note on Dead-Lettering: If payload parsing or course matching fails, the event
     * is forwarded to the DLT without reserving its eventId in processedEventRegistry.
     * Consequently, redeliveries of malformed payloads are not deduplicated, ensuring
     * each failure is traceable and that corrected events can be reprocessed.
     * @param record Kafka consumer record
     * @param envelope parsed envelope
     * @param eventId the event identifier for tracing
     */
    private void handleSurvey(ConsumerRecord<String, String> record,
                              EventEnvelope<JsonNode> envelope,
                              String eventId) {
        Optional<SurveyAnswered> parsed = surveyParser.parse(envelope.payload());
        if (parsed.isEmpty()) {
            log.warn("Discarded unparseable SURVEY_SUBMITTED payload for eventId={}", eventId);
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "unparseable SURVEY_SUBMITTED payload");
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, envelope.organizationId(),
                    IngestionFailureReason.INVALID_PAYLOAD, "unparseable SURVEY_SUBMITTED payload"));
            return;
        }

        if (!parsed.get().courseId().equals(record.key())) {
            // Only the record key was checked against the organization:
            // a payload naming another course would write into a course
            // this organization does not own.
            log.error("SURVEY_SUBMITTED payload course differs from the record key on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "SURVEY_SUBMITTED course does not match the record key");
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, null,
                    IngestionFailureReason.ORGANIZATION_MISMATCH, "SURVEY_SUBMITTED course does not match the record key"));
            return;
        }

        if (!processedEventRegistry.shouldProcess(envelope.organizationId(), eventId, envelope.eventType(),
                record.topic(), CONSUMER_NAME)) {
            log.debug(DUPLICATE_LOG, eventId);
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DUPLICATE);
            return;
        }

        log.info(RECEIVED_LOG,
                envelope.eventType(), eventId, envelope.eventVersion());
        surveyIngestion.record(parsed.get().withOrganizationId(envelope.organizationId()));
        ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.PROCESSED);
    }

    /**
     * Ingests the closed survey summary; the caller already checked the flag.
     * Note on Dead-Lettering: If payload parsing or course matching fails, the event
     * is forwarded to the DLT without reserving its eventId in processedEventRegistry.
     * Consequently, redeliveries of malformed payloads are not deduplicated, ensuring
     * each failure is traceable and that corrected events can be reprocessed.
     *
     * @param record Kafka consumer record
     * @param envelope parsed envelope
     * @param eventId the event identifier for tracing
     */
    private void handleSurveySummaryClosed(ConsumerRecord<String, String> record,
                                          EventEnvelope<JsonNode> envelope,
                                          String eventId) {
        Optional<SurveySummaryClosed> parsed = surveySummaryClosedParser.parse(envelope.payload());
        if (parsed.isEmpty()) {
            log.warn("Discarded unparseable or privacy-violating SURVEY_SUMMARY_CLOSED payload for eventId={}", eventId);
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "unparseable or privacy-violating SURVEY_SUMMARY_CLOSED payload");
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, envelope.organizationId(),
                    IngestionFailureReason.INVALID_PAYLOAD,
                    "unparseable or privacy-violating SURVEY_SUMMARY_CLOSED payload"));
            return;
        }

        if (!parsed.get().courseId().equals(record.key())) {
            // Only the record key was checked against the organization:
            // a payload naming another course would overwrite a summary
            // this organization does not own.
            log.error("SURVEY_SUMMARY_CLOSED payload course differs from the record key on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "SURVEY_SUMMARY_CLOSED course does not match the record key");
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, null,
                    IngestionFailureReason.ORGANIZATION_MISMATCH,
                    "SURVEY_SUMMARY_CLOSED course does not match the record key"));
            return;
        }

        if (!processedEventRegistry.shouldProcess(envelope.organizationId(), eventId, envelope.eventType(),
                record.topic(), CONSUMER_NAME)) {
            log.debug(DUPLICATE_LOG, eventId);
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DUPLICATE);
            return;
        }

        log.info(RECEIVED_LOG,
                envelope.eventType(), eventId, envelope.eventVersion());
        surveyIngestion.recordClosed(parsed.get().withOrganizationId(envelope.organizationId()));
        ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.PROCESSED);
    }

    /**
     * Stores the final status counts of an archived cohort (tpi-course#289).
     * A malformed payload goes to the DLT without reserving its eventId; an
     * event without counts is registered, but there is nothing to store.
     * @param record the Kafka record (key = cohort id)
     * @param envelope the envelope, with its organization resolved
     * @param eventId the event identifier for tracing
     */
    private void handleCohortArchived(ConsumerRecord<String, String> record,
                                      EventEnvelope<JsonNode> envelope,
                                      String eventId) {
        CohortArchivedParseResult parsed = cohortArchivedParser.parse(envelope.payload());
        if (parsed.kind() == CohortArchivedParseResult.Kind.INVALID) {
            String reason = "malformed COURSE_COHORT_ARCHIVED payload: " + parsed.reason();
            log.warn("Discarded {} for eventId={}", reason, eventId);
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), reason);
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, envelope.organizationId(),
                    IngestionFailureReason.INVALID_PAYLOAD, reason));
            return;
        }

        CohortArchived cohort = parsed.cohort();
        if (cohort != null && !cohort.courseId().equals(record.key())) {
            // Only the record key was checked against the organization: a
            // payload naming another cohort would overwrite counts this
            // organization does not own.
            log.error("{} on {} partition={} offset={}", KEY_MISMATCH,
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(),
                    record.value(), KEY_MISMATCH);
            ingestionRecorder.recordFailure(IngestionFailureReport.deadLettered(
                    SOURCE_TEAM, CONSUMER_NAME, record, envelope, null,
                    IngestionFailureReason.ORGANIZATION_MISMATCH, KEY_MISMATCH));
            return;
        }

        if (!processedEventRegistry.shouldProcess(envelope.organizationId(), eventId, envelope.eventType(),
                record.topic(), CONSUMER_NAME)) {
            log.debug(DUPLICATE_LOG, eventId);
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DUPLICATE);
            return;
        }

        log.info(RECEIVED_LOG,
                envelope.eventType(), eventId, envelope.eventVersion());
        if (cohort != null) {
            cohortOutcomeIngestion.record(cohort.withOrganizationId(envelope.organizationId()));
        } else {
            log.debug("COURSE_COHORT_ARCHIVED eventId={} has no counts", eventId);
        }
        ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.PROCESSED);
    }

    // The surveys and the archived cohorts each have their own flag.
    private boolean isSwitchedOff(String eventType) {
        if (isSurveyEvent(eventType)) {
            return !surveyIngestionProperties.isT02SurveyEnabled();
        }
        return COHORT_ARCHIVED_EVENT_TYPE.equals(eventType)
                && !surveyIngestionProperties.isT02CohortArchivedEnabled();
    }

    private static boolean isSurveyEvent(String eventType) {
        return SURVEY_SUBMITTED_EVENT_TYPE.equals(eventType) || SURVEY_SUMMARY_CLOSED_EVENT_TYPE.equals(eventType);
    }
}
