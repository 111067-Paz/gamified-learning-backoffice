package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import ar.edu.utn.frc.tup.p4.reporting.entities.CohortRoster;
import ar.edu.utn.frc.tup.p4.reporting.entities.CohortStudentId;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import ar.edu.utn.frc.tup.p4.reporting.entities.ProjectionCheckpoint;
import ar.edu.utn.frc.tup.p4.reporting.entities.StudentActivitySummary;
import ar.edu.utn.frc.tup.p4.reporting.repositories.CohortRosterRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ProjectionCheckpointRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.StudentActivitySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.StudentRiskRecomputationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Reprocessing, idempotency, failure-rollback and checkpoint tests for {@link ReadModelProjectorImpl} (10-M2, #305).
 * Validates batch transitions, reprocessing resilience, safety lag boundaries, and independent projector checkpoints.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
class ReadModelProjectorReprocessingTest {

    private static final OffsetDateTime REFERENCE_NOW = OffsetDateTime.of(2026, 10, 3, 16, 0, 0, 0, ZoneOffset.UTC);
    private static final CohortStudentId STUDENT_A = new CohortStudentId("course-101", "student-001");
    private static final int BATCH_SIZE = 10;
    private static final long SAFETY_LAG_MS = 1000L;

    @Mock
    private IngestedEventRepository ingestedEventRepository;

    @Mock
    private ProjectionCheckpointRepository projectionCheckpointRepository;

    @Mock
    private StudentActivitySummaryRepository studentActivitySummaryRepository;

    @Mock
    private CohortRosterRepository cohortRosterRepository;

    @Mock
    private ChallengeOutcomeParser challengeOutcomeParser;

    @Mock
    private RosterEnrollmentParser rosterEnrollmentParser;

    @Mock
    private StudentRiskRecomputationService studentRiskRecomputationService;

    private ReadModelProjectionProperties properties;
    private ReadModelProjectorImpl projector;
    private ProjectionCheckpoint challengeCheckpoint;
    private ProjectionCheckpoint rosterCheckpoint;

    @BeforeEach
    void setUp() {
        properties = new ReadModelProjectionProperties();
        properties.setSafetyLagMs(SAFETY_LAG_MS);
        properties.setT02RosterEnabled(false);

        projector = new ReadModelProjectorImpl(
                ingestedEventRepository,
                projectionCheckpointRepository,
                studentActivitySummaryRepository,
                cohortRosterRepository,
                challengeOutcomeParser,
                rosterEnrollmentParser,
                studentRiskRecomputationService,
                properties
        );

        challengeCheckpoint = ProjectionCheckpoint.initial(ReadModelProjectorImpl.PROJECTOR_NAME);
        rosterCheckpoint = ProjectionCheckpoint.initial(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME);
    }

    private static IngestedEvent buildEvent(UUID id, String eventType, OffsetDateTime receivedAt) {
        IngestedEvent event = new IngestedEvent();
        event.setId(id);
        event.setEventId(id.toString());
        event.setEventType(eventType);
        event.setTopic("challenges.events");
        event.setSourceTeam("T03");
        event.setReceivedAt(receivedAt);
        event.setOccurredAt(receivedAt.minusSeconds(2));
        event.setPayload("{}");
        return event;
    }

    // -------------------------------------------------------------------------
    // 1. Idempotency and Non-Regression tests
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Multiple events for the same student in a single batch aggregate correctly without overwriting")
    void projectChallengeBatch_multipleEventsSameStudent_aggregatesCountersAccurately() {
        // GIVEN: 3 events in the batch for student A (pass, pass, fail)
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        UUID id3 = UUID.randomUUID();
        IngestedEvent ev1 = buildEvent(id1, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(5));
        IngestedEvent ev2 = buildEvent(id2, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(4));
        IngestedEvent ev3 = buildEvent(id3, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(3));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev1, ev2, ev3));

        when(challengeOutcomeParser.parse(ev1)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.APPROVED, REFERENCE_NOW.minusMinutes(5))));
        when(challengeOutcomeParser.parse(ev2)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.APPROVED, REFERENCE_NOW.minusMinutes(4))));
        when(challengeOutcomeParser.parse(ev3)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.DISAPPROVED, REFERENCE_NOW.minusMinutes(3))));

        when(studentActivitySummaryRepository.findById(STUDENT_A)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(STUDENT_A)).thenReturn(false);

        // WHEN: Batch is projected
        ProjectionBatchResult result = projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Exactly one summary is saved with 3 attempts (2 passed, 1 failed) and latest activity
        assertEquals(3, result.projectedEvents());
        ArgumentCaptor<StudentActivitySummary> summaryCaptor = ArgumentCaptor.forClass(StudentActivitySummary.class);
        verify(studentActivitySummaryRepository).save(summaryCaptor.capture());

        StudentActivitySummary saved = summaryCaptor.getValue();
        assertEquals(3, saved.getAttempts());
        assertEquals(2, saved.getPassed());
        assertEquals(1, saved.getFailed());
        assertEquals(REFERENCE_NOW.minusMinutes(3), saved.getLastActivityAt());
    }

    @Test
    @DisplayName("Older completedAt timestamp does not regress newer lastActivityAt")
    void projectChallengeBatch_outOfOrderTimestamp_preservesLatestActivity() {
        // GIVEN: Event 1 completed at T-1min, Event 2 completed at T-10min (out of chronological order)
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        IngestedEvent ev1 = buildEvent(id1, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(1));
        IngestedEvent ev2 = buildEvent(id2, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusSeconds(30));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev1, ev2));

        when(challengeOutcomeParser.parse(ev1)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.APPROVED, REFERENCE_NOW.minusMinutes(1))));
        when(challengeOutcomeParser.parse(ev2)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.APPROVED, REFERENCE_NOW.minusMinutes(10))));

        when(studentActivitySummaryRepository.findById(STUDENT_A)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(STUDENT_A)).thenReturn(true);

        // WHEN: Batch is projected
        projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: lastActivityAt preserves the newer timestamp (T-1min), not regressing to T-10min
        ArgumentCaptor<StudentActivitySummary> summaryCaptor = ArgumentCaptor.forClass(StudentActivitySummary.class);
        verify(studentActivitySummaryRepository).save(summaryCaptor.capture());
        assertEquals(REFERENCE_NOW.minusMinutes(1), summaryCaptor.getValue().getLastActivityAt());
    }

    @Test
    @DisplayName("Derived roster derivation is idempotent and never duplicates existing cohort roster rows")
    void projectChallengeBatch_existingRosterEntry_doesNotSaveDuplicateRoster() {
        // GIVEN: Student is already registered in cohort_roster
        UUID id1 = UUID.randomUUID();
        IngestedEvent ev1 = buildEvent(id1, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(2));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev1));

        when(challengeOutcomeParser.parse(ev1)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.APPROVED, REFERENCE_NOW.minusMinutes(2))));

        when(studentActivitySummaryRepository.findById(STUDENT_A)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(STUDENT_A)).thenReturn(true);

        // WHEN: Batch is projected
        projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Roster repository is never saved for this already-existing student
        verify(cohortRosterRepository, never()).save(any(CohortRoster.class));
    }

    @Test
    @DisplayName("T02 repeated enrollments update in place without creating duplicate entries")
    void projectRosterBatch_repeatedT02Enrollments_updatesInPlace() {
        // GIVEN: Existing roster entry from T03 derivation
        CohortRoster existing = new CohortRoster(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                REFERENCE_NOW.minusDays(10), ReadModelProjectorImpl.DERIVED_ROSTER_SOURCE);
        UUID id = UUID.randomUUID();
        IngestedEvent ev = buildEvent(id, RosterEnrollmentParser.ROSTER_UPDATED, REFERENCE_NOW.minusMinutes(1));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME))
                .thenReturn(Optional.of(rosterCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES),
                eq(rosterCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev));

        OffsetDateTime officialEnrollment = REFERENCE_NOW.minusDays(15);
        when(rosterEnrollmentParser.parse(ev)).thenReturn(Optional.of(
                new RosterEnrollment(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(), officialEnrollment)));
        when(cohortRosterRepository.findById(STUDENT_A)).thenReturn(Optional.of(existing));

        // WHEN: Roster batch is projected
        projector.projectRosterBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Existing entry is updated with official date and source T02_SYNC
        ArgumentCaptor<CohortRoster> rosterCaptor = ArgumentCaptor.forClass(CohortRoster.class);
        verify(cohortRosterRepository).save(rosterCaptor.capture());
        CohortRoster updated = rosterCaptor.getValue();
        assertEquals(officialEnrollment, updated.getEnrolledAt());
        assertEquals(ReadModelProjectorImpl.T02_ROSTER_SOURCE, updated.getSource());
    }

    // -------------------------------------------------------------------------
    // 2. Reprocessing and Transactional Failure Rollback tests
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("When summary persistence fails: checkpoint does not advance and enables retry on next run")
    void projectChallengeBatch_databaseFailureOnSummarySave_checkpointDoesNotAdvance() {
        // GIVEN: Event in queue, but database save throws an unexpected exception
        UUID id = UUID.randomUUID();
        IngestedEvent ev = buildEvent(id, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(1));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev));

        when(challengeOutcomeParser.parse(ev)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.APPROVED, REFERENCE_NOW.minusMinutes(1))));

        when(studentActivitySummaryRepository.findById(STUDENT_A)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(STUDENT_A)).thenReturn(false);
        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenThrow(new RuntimeException("Simulated DB connection timeout"));

        // WHEN / THEN: Exception propagates out so Spring rolls back transaction
        assertThrows(RuntimeException.class, () -> projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE));

        // THEN: Checkpoint repository save is never reached; position is not advanced
        verify(projectionCheckpointRepository, never()).save(any(ProjectionCheckpoint.class));
        assertEquals(new UUID(0L, 0L), challengeCheckpoint.getLastEventRowId());
    }

    @Test
    @DisplayName("Resetting the checkpoint to initial allows full reprocessing from the beginning")
    void projectChallengeBatch_checkpointResetToBeginning_replaysEvents() {
        // GIVEN: Checkpoint has no row in DB, representing an initial or wiped checkpoint
        UUID id1 = UUID.randomUUID();
        IngestedEvent ev1 = buildEvent(id1, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusDays(2));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.empty()); // No row -> fallback to ProjectionCheckpoint.initial()
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                any(ProjectionCheckpoint.class),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev1));

        when(challengeOutcomeParser.parse(ev1)).thenReturn(Optional.of(
                new ChallengeOutcome(STUDENT_A.getCourseId(), STUDENT_A.getStudentId(),
                        ChallengeVerdict.APPROVED, REFERENCE_NOW.minusDays(2))));
        when(studentActivitySummaryRepository.findById(STUDENT_A)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(STUDENT_A)).thenReturn(true);

        // WHEN: Batch is projected
        ProjectionBatchResult result = projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Event is processed and checkpoint is saved with the replayed event's position
        assertEquals(1, result.projectedEvents());
        ArgumentCaptor<ProjectionCheckpoint> checkpointCaptor = ArgumentCaptor.forClass(ProjectionCheckpoint.class);
        verify(projectionCheckpointRepository).save(checkpointCaptor.capture());

        ProjectionCheckpoint savedCheckpoint = checkpointCaptor.getValue();
        assertEquals(id1, savedCheckpoint.getLastEventRowId());
        assertEquals(ev1.getReceivedAt(), savedCheckpoint.getLastReceivedAt());
    }

    @Test
    @DisplayName("Skipping a poison event advances checkpoint past exactly that event without halting queue")
    void skipNextEvent_poisonEvent_advancesCheckpointPastIt() {
        // GIVEN: Poison event at position row ID
        UUID poisonId = UUID.randomUUID();
        IngestedEvent poison = buildEvent(poisonId, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(2));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, 1))))
                .thenReturn(List.of(poison));

        // WHEN: Event is skipped
        Optional<String> skippedId = projector.skipNextEvent(ReadModelProjectorImpl.PROJECTOR_NAME, REFERENCE_NOW);

        // THEN: The poison event ID is returned and the checkpoint advances past it
        assertTrue(skippedId.isPresent());
        assertEquals(poison.getEventId(), skippedId.get());
        assertEquals(poisonId, challengeCheckpoint.getLastEventRowId());
        assertEquals(poison.getReceivedAt(), challengeCheckpoint.getLastReceivedAt());
        verify(projectionCheckpointRepository).save(challengeCheckpoint);
    }

    @Test
    @DisplayName("Skipping when queue is empty returns Optional.empty and does not save checkpoint")
    void skipNextEvent_emptyQueue_returnsEmptyOptional() {
        // GIVEN: No events waiting
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, 1))))
                .thenReturn(List.of());

        // WHEN
        Optional<String> skippedId = projector.skipNextEvent(ReadModelProjectorImpl.PROJECTOR_NAME, REFERENCE_NOW);

        // THEN
        assertFalse(skippedId.isPresent());
        verify(projectionCheckpointRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // 3. Multi-Batch Checkpoint Transitions & Independence
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Consecutive batches advance the checkpoint incrementally from batch 1 to batch 2")
    void projectChallengeBatch_consecutiveBatches_advancesCheckpointSequentially() {
        // GIVEN: Batch 1 has events 100 to 102
        UUID id100 = UUID.randomUUID();
        UUID id101 = UUID.randomUUID();
        UUID id102 = UUID.randomUUID();
        IngestedEvent ev100 = buildEvent(id100, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(10));
        IngestedEvent ev101 = buildEvent(id101, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(9));
        IngestedEvent ev102 = buildEvent(id102, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(8));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev100, ev101, ev102));

        when(challengeOutcomeParser.parse(any())).thenReturn(Optional.empty()); // No-op parse for brevity

        // WHEN: Batch 1 executes
        ProjectionBatchResult result1 = projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Checkpoint advances to event 102
        assertEquals(3, result1.projectedEvents());
        assertEquals(id102, challengeCheckpoint.getLastEventRowId());
        assertEquals(ev102.getReceivedAt(), challengeCheckpoint.getLastReceivedAt());
        verify(projectionCheckpointRepository, times(1)).save(challengeCheckpoint);

        // GIVEN: Batch 2 has events 103 and 104
        UUID id103 = UUID.randomUUID();
        UUID id104 = UUID.randomUUID();
        IngestedEvent ev103 = buildEvent(id103, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(7));
        IngestedEvent ev104 = buildEvent(id104, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(6));

        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(challengeCheckpoint),
                any(OffsetDateTime.class),
                eq(PageRequest.of(0, BATCH_SIZE))))
                .thenReturn(List.of(ev103, ev104));

        // WHEN: Batch 2 executes
        ProjectionBatchResult result2 = projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Checkpoint advances to event 104
        assertEquals(2, result2.projectedEvents());
        assertEquals(id104, challengeCheckpoint.getLastEventRowId());
        assertEquals(ev104.getReceivedAt(), challengeCheckpoint.getLastReceivedAt());
        verify(projectionCheckpointRepository, times(2)).save(challengeCheckpoint);
    }

    @Test
    @DisplayName("Challenge projector and Roster projector maintain strictly independent checkpoints")
    void projectors_challengeAndRoster_maintainIndependentCheckpoints() {
        // GIVEN: Challenge event at row 200, Roster event at row 500
        UUID idChallenge = UUID.randomUUID();
        UUID idRoster = UUID.randomUUID();
        IngestedEvent challengeEv = buildEvent(idChallenge, ChallengeOutcomeParser.CHALLENGE_COMPLETED, REFERENCE_NOW.minusMinutes(5));
        IngestedEvent rosterEv = buildEvent(idRoster, RosterEnrollmentParser.ROSTER_UPDATED, REFERENCE_NOW.minusMinutes(2));

        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME))
                .thenReturn(Optional.of(rosterCheckpoint));

        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES), eq(challengeCheckpoint), any(), any()))
                .thenReturn(List.of(challengeEv));
        when(ingestedEventRepository.findProjectableAfter(
                eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES), eq(rosterCheckpoint), any(), any()))
                .thenReturn(List.of(rosterEv));

        when(challengeOutcomeParser.parse(challengeEv)).thenReturn(Optional.empty());
        when(rosterEnrollmentParser.parse(rosterEv)).thenReturn(Optional.empty());

        // WHEN: Both projections run
        projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);
        projector.projectRosterBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Each checkpoint holds its respective row ID and never mutates the other
        assertEquals(idChallenge, challengeCheckpoint.getLastEventRowId());
        assertEquals(idRoster, rosterCheckpoint.getLastEventRowId());
    }

    @Test
    @DisplayName("Safety lag calculation deducts configured milliseconds from current timestamp")
    void projectChallengeBatch_safetyLag_deductsConfiguredDuration() {
        // GIVEN: Safety lag configured to 5000 ms
        properties.setSafetyLagMs(5000L);
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(challengeCheckpoint));

        ArgumentCaptor<OffsetDateTime> lagCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        when(ingestedEventRepository.findProjectableAfter(any(), any(), lagCaptor.capture(), any()))
                .thenReturn(List.of());

        // WHEN: Batch is executed
        projector.projectChallengeBatch(REFERENCE_NOW, BATCH_SIZE);

        // THEN: Query receivedUntil is exactly REFERENCE_NOW - 5 seconds
        OffsetDateTime capturedUntil = lagCaptor.getValue();
        assertEquals(REFERENCE_NOW.minus(Duration.ofMillis(5000L)), capturedUntil);
    }
}
