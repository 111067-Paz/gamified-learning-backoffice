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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReadModelProjectorImplTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 10, 1, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final CohortStudentId KEY = new CohortStudentId("c-1", "u-1");

    @Mock
    private IngestedEventRepository ingestedEventRepository;

    @Mock
    private ProjectionCheckpointRepository projectionCheckpointRepository;

    @Mock
    private StudentActivitySummaryRepository studentActivitySummaryRepository;

    @Mock
    private CohortRosterRepository cohortRosterRepository;

    @Mock
    private StudentRiskRecomputationService studentRiskRecomputationService;

    private ReadModelProjectionProperties properties;

    private ReadModelProjectorImpl projector;

    private ProjectionCheckpoint checkpoint;

    @BeforeEach
    void setUp() {
        properties = new ReadModelProjectionProperties();
        properties.setBatchSize(10);
        properties.setSafetyLagMs(5_000L);
        ObjectMapper objectMapper = new ObjectMapper();
        projector = new ReadModelProjectorImpl(ingestedEventRepository, projectionCheckpointRepository,
                studentActivitySummaryRepository, cohortRosterRepository,
                new ChallengeOutcomeParser(objectMapper), new RosterEnrollmentParser(objectMapper),
                studentRiskRecomputationService, properties);
        checkpoint = ProjectionCheckpoint.initial(ReadModelProjectorImpl.PROJECTOR_NAME);
    }

    private static IngestedEvent event(String eventType, String payload, int minutesAgo) {
        IngestedEvent event = new IngestedEvent();
        event.setId(UUID.randomUUID());
        event.setEventId("evt-" + minutesAgo);
        event.setEventType(eventType);
        event.setOccurredAt(NOW.minusMinutes(minutesAgo));
        event.setReceivedAt(NOW.minusMinutes(minutesAgo));
        event.setPayload(payload);
        return event;
    }

    private static IngestedEvent completed(String status, int minutesAgo) {
        return event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"id_user\":\"u-1\",\"id_course\":\"c-1\",\"result\":{\"status\":\"" + status + "\","
                        + "\"completedAt\":\"" + NOW.minusMinutes(minutesAgo) + "\"}}",
                minutesAgo);
    }

    private void givenEvents(IngestedEvent... events) {
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));
        when(ingestedEventRepository.findProjectableAfter(anyCollection(), any(), any(), any(), any()))
                .thenReturn(List.of(events));
    }

    // With T02 enabled both projections query the same repository, so each
    // one is stubbed by its own event types.
    private void givenChallengeEvents(IngestedEvent... events) {
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));
        when(ingestedEventRepository.findProjectableAfter(eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                any(), any(), any(), any())).thenReturn(List.of(events));
    }

    private void givenRosterEvents(ProjectionCheckpoint rosterCheckpoint, IngestedEvent... events) {
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME))
                .thenReturn(Optional.of(rosterCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES),
                any(), any(), any(), any())).thenReturn(List.of(events));
    }

    private static IngestedEvent enrollment(int minutesAgo) {
        return event(RosterEnrollmentParser.ROSTER_UPDATED,
                "{\"courseId\":\"c-1\",\"studentId\":\"u-1\",\"enrolledAt\":\"2026-09-01T00:00:00Z\"}",
                minutesAgo);
    }

    private StudentActivitySummary savedSummary() {
        ArgumentCaptor<StudentActivitySummary> captor = ArgumentCaptor.forClass(StudentActivitySummary.class);
        verify(studentActivitySummaryRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Nothing new after the checkpoint: no writes and the checkpoint stays")
    void projectNextBatch_noNewEvents_returnsEmptyWithoutWrites() {
        // GIVEN
        givenEvents();

        // WHEN
        ProjectionBatchResult result = projector.projectNextBatch(NOW);

        // THEN
        assertEquals(ProjectionBatchResult.EMPTY, result);
        verify(projectionCheckpointRepository, never()).save(any());
        verifyNoInteractions(studentActivitySummaryRepository, studentRiskRecomputationService);
    }

    @Test
    @DisplayName("A pass and a failure of the same student count once each and recompute the risk once")
    void projectNextBatch_approvedThenDisapproved_countsBothAndRecomputesOnce() {
        // GIVEN
        givenEvents(completed("APPROVED", 9), completed("DISAPPROVE", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        ProjectionBatchResult result = projector.projectNextBatch(NOW);

        // THEN
        StudentActivitySummary summary = savedSummary();
        assertEquals(2, summary.getAttempts());
        assertEquals(1, summary.getPassed());
        assertEquals(1, summary.getFailed());
        assertEquals(NOW.minusMinutes(3), summary.getLastActivityAt());
        verify(studentRiskRecomputationService).recomputeStudentRisk("c-1", "u-1", NOW);
        assertEquals(new ProjectionBatchResult(2, 1, false), result);
    }

    @Test
    @DisplayName("The checkpoint moves to the last projected event in the same batch")
    void projectNextBatch_events_advancesCheckpointToLastEvent() {
        // GIVEN
        IngestedEvent last = completed("APPROVED", 1);
        givenEvents(completed("APPROVED", 4), last);
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN
        verify(projectionCheckpointRepository).save(checkpoint);
        assertEquals(last.getReceivedAt(), checkpoint.getLastReceivedAt());
        assertEquals(last.getId(), checkpoint.getLastEventRowId());
    }

    @Test
    @DisplayName("An aborted attempt only updates the last activity")
    void projectNextBatch_aborted_updatesActivityWithoutCounting() {
        // GIVEN
        givenEvents(event(ChallengeOutcomeParser.CHALLENGE_ABORTED,
                "{\"id_user\":\"u-1\",\"id_course\":\"c-1\",\"closure_reason\":\"ABANDONED\","
                        + "\"result\":{\"status\":null,\"completedAt\":\"" + NOW.minusMinutes(2) + "\"}}",
                2));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN
        StudentActivitySummary summary = savedSummary();
        assertEquals(0, summary.getAttempts());
        assertEquals(0, summary.getFailed());
        assertEquals(NOW.minusMinutes(2), summary.getLastActivityAt());
    }

    @Test
    @DisplayName("Existing counters are incremented and an older event never moves the activity back")
    void projectNextBatch_existingSummary_incrementsAndKeepsLatestActivity() {
        // GIVEN
        StudentActivitySummary existing = new StudentActivitySummary();
        existing.setCourseId("c-1");
        existing.setStudentId("u-1");
        existing.setAttempts(5);
        existing.setPassed(4);
        existing.setFailed(1);
        existing.setLastActivityAt(NOW.minusMinutes(1));
        givenEvents(completed("APPROVED", 30));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.of(existing));

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN
        StudentActivitySummary summary = savedSummary();
        assertEquals(6, summary.getAttempts());
        assertEquals(5, summary.getPassed());
        assertEquals(NOW.minusMinutes(1), summary.getLastActivityAt());
    }

    @Test
    @DisplayName("Without T02, a student seen in T03 is added to the roster once, as derived")
    void projectNextBatch_newStudentWithoutT02_derivesRosterEntryOnce() {
        // GIVEN
        givenEvents(completed("APPROVED", 9), completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(KEY)).thenReturn(false);

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN
        ArgumentCaptor<CohortRoster> captor = ArgumentCaptor.forClass(CohortRoster.class);
        verify(cohortRosterRepository, times(1)).existsById(KEY);
        verify(cohortRosterRepository).save(captor.capture());
        assertEquals(ReadModelProjectorImpl.DERIVED_ROSTER_SOURCE, captor.getValue().getSource());
        assertEquals(NOW.minusMinutes(9), captor.getValue().getEnrolledAt());
    }

    @Test
    @DisplayName("A student already in the roster is not added again")
    void projectNextBatch_studentAlreadyInRoster_doesNotDerive() {
        // GIVEN
        givenEvents(completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(KEY)).thenReturn(true);

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN
        verify(cohortRosterRepository, never()).save(any());
    }

    @Test
    @DisplayName("With T02 enabled its enrollment replaces the derived entry and T03 no longer derives")
    void projectNextBatch_t02Enabled_enrollsFromT02AndStopsDeriving() {
        // GIVEN
        properties.setT02RosterEnabled(true);
        CohortRoster derived = new CohortRoster("c-1", "u-1", NOW.minusDays(3),
                ReadModelProjectorImpl.DERIVED_ROSTER_SOURCE);
        givenRosterEvents(ProjectionCheckpoint.initial(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME),
                enrollment(8));
        givenChallengeEvents(completed("APPROVED", 3));
        when(cohortRosterRepository.findById(KEY)).thenReturn(Optional.of(derived));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        ProjectionBatchResult result = projector.projectNextBatch(NOW);

        // THEN
        assertEquals(new ProjectionBatchResult(2, 1, false), result);
        verify(cohortRosterRepository).save(derived);
        assertEquals(ReadModelProjectorImpl.T02_ROSTER_SOURCE, derived.getSource());
        assertEquals(OffsetDateTime.of(2026, 9, 1, 0, 0, 0, 0, ZoneOffset.UTC), derived.getEnrolledAt());
        verify(cohortRosterRepository, never()).existsById(any());
    }

    @Test
    @DisplayName("Turning T02 on later reads the roster from its own checkpoint, not from the challenge one")
    void projectNextBatch_t02EnabledLater_readsRosterFromItsOwnCheckpoint() {
        // GIVEN: challenges already projected up to a minute ago, roster never ran
        properties.setT02RosterEnabled(true);
        IngestedEvent lastChallenge = completed("APPROVED", 1);
        checkpoint.setLastReceivedAt(lastChallenge.getReceivedAt());
        checkpoint.setLastEventRowId(lastChallenge.getId());
        ProjectionCheckpoint rosterCheckpoint =
                ProjectionCheckpoint.initial(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME);
        IngestedEvent oldEnrollment = enrollment(60 * 24 * 30);
        givenRosterEvents(rosterCheckpoint, oldEnrollment);
        givenChallengeEvents();
        when(cohortRosterRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN: the enrollment of a month ago is read and only the roster position moves
        verify(ingestedEventRepository).findProjectableAfter(eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES),
                eq(OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)), eq(new UUID(0L, 0L)),
                eq(NOW.minusSeconds(5)), any(Pageable.class));
        verify(cohortRosterRepository).save(any(CohortRoster.class));
        assertEquals(oldEnrollment.getReceivedAt(), rosterCheckpoint.getLastReceivedAt());
        assertEquals(oldEnrollment.getId(), rosterCheckpoint.getLastEventRowId());
        assertEquals(lastChallenge.getId(), checkpoint.getLastEventRowId());
        verify(projectionCheckpointRepository).save(rosterCheckpoint);
        verify(projectionCheckpointRepository, never()).save(checkpoint);
    }

    @Test
    @DisplayName("With T02 off the roster checkpoint is never locked nor moved")
    void projectNextBatch_t02Disabled_neverTouchesRosterCheckpoint() {
        // GIVEN
        givenEvents(completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN
        verify(projectionCheckpointRepository, never()).lockByProjector(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME);
        verify(ingestedEventRepository, never()).findProjectableAfter(eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES),
                any(), any(), any(), any());
    }

    @Test
    @DisplayName("A full roster batch reports that more events may be waiting, even without challenges")
    void projectNextBatch_fullRosterBatchWithoutChallenges_hasMore() {
        // GIVEN
        properties.setT02RosterEnabled(true);
        properties.setBatchSize(1);
        givenRosterEvents(ProjectionCheckpoint.initial(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME),
                enrollment(8));
        givenChallengeEvents();
        when(cohortRosterRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        ProjectionBatchResult result = projector.projectNextBatch(NOW);

        // THEN
        assertEquals(new ProjectionBatchResult(1, 0, true), result);
    }

    @Test
    @DisplayName("A full batch reports that more events may be waiting")
    void projectNextBatch_fullBatch_hasMore() {
        // GIVEN
        properties.setBatchSize(2);
        givenEvents(completed("APPROVED", 9), completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        ProjectionBatchResult result = projector.projectNextBatch(NOW);

        // THEN
        assertTrue(result.hasMore());
    }

    @Test
    @DisplayName("Without a checkpoint row it starts from the beginning, leaving out the safety lag")
    void projectNextBatch_noCheckpointRow_startsFromBeginningUpToSafetyLag() {
        // GIVEN
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.empty());
        when(ingestedEventRepository.findProjectableAfter(anyCollection(), any(), any(), any(), any()))
                .thenReturn(List.of());

        // WHEN
        projector.projectNextBatch(NOW);

        // THEN
        verify(ingestedEventRepository).findProjectableAfter(
                eq(List.of(ChallengeOutcomeParser.CHALLENGE_COMPLETED, ChallengeOutcomeParser.CHALLENGE_ABORTED)),
                eq(OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)), eq(new UUID(0L, 0L)),
                eq(NOW.minusSeconds(5)), any(Pageable.class));
    }

    @Test
    @DisplayName("An id longer than the V19 column is skipped but the checkpoint still advances")
    void projectNextBatch_idTooLong_skipsEventAndAdvances() {
        // GIVEN
        String longId = "x".repeat(ReadModelProjectorImpl.MAX_ID_LENGTH + 1);
        givenEvents(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"studentId\":\"" + longId + "\",\"courseId\":\"c-1\",\"resultado\":\"APROBADO\"}", 2));

        // WHEN
        ProjectionBatchResult result = projector.projectNextBatch(NOW);

        // THEN
        verifyNoInteractions(studentActivitySummaryRepository, studentRiskRecomputationService);
        verify(projectionCheckpointRepository).save(checkpoint);
        assertEquals(new ProjectionBatchResult(1, 0, false), result);
    }

    @Test
    @DisplayName("Unreadable events are skipped without failing the batch")
    void projectNextBatch_unreadablePayload_skipsIt() {
        // GIVEN
        givenEvents(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED, "{ not json", 2));

        // WHEN
        ProjectionBatchResult result = projector.projectNextBatch(NOW);

        // THEN
        assertFalse(result.hasMore());
        assertEquals(0, result.affectedStudents());
        verify(projectionCheckpointRepository).save(checkpoint);
    }
}
