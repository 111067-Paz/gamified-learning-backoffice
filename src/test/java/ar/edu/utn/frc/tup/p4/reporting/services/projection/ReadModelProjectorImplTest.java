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
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReadModelProjectorImplTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 10, 1, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime EPOCH = OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final CohortStudentId KEY = new CohortStudentId("c-1", "u-1");
    private static final int BATCH = 10;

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

    @Mock
    private TenantContext tenantContext;

    private ReadModelProjectionProperties properties;

    private ReadModelProjectorImpl projector;

    private ProjectionCheckpoint checkpoint;

    private ProjectionCheckpoint rosterCheckpoint;

    @BeforeEach
    void setUp() {
        properties = new ReadModelProjectionProperties();
        properties.setSafetyLagMs(5_000L);
        ObjectMapper objectMapper = new ObjectMapper();
        projector = new ReadModelProjectorImpl(ingestedEventRepository, projectionCheckpointRepository,
                studentActivitySummaryRepository, cohortRosterRepository,
                new ChallengeOutcomeParser(objectMapper), new RosterEnrollmentParser(objectMapper),
                studentRiskRecomputationService, properties, tenantContext);
        checkpoint = ProjectionCheckpoint.initial(ReadModelProjectorImpl.PROJECTOR_NAME);
        rosterCheckpoint = ProjectionCheckpoint.initial(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME);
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

    private static IngestedEvent enrollment(int minutesAgo) {
        return event(RosterEnrollmentParser.ROSTER_UPDATED,
                "{\"courseId\":\"c-1\",\"studentId\":\"u-1\",\"enrolledAt\":\"2026-09-01T00:00:00Z\"}",
                minutesAgo);
    }

    private void givenChallengeEvents(IngestedEvent... events) {
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));
        when(ingestedEventRepository.findProjectableAfter(eq(ReadModelProjectorImpl.CHALLENGE_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                any(), any(), any())).thenReturn(List.of(events));
    }

    private void givenRosterEvents(IngestedEvent... events) {
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME))
                .thenReturn(Optional.of(rosterCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(eq(ReadModelProjectorImpl.ROSTER_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES),
                any(), any(), any())).thenReturn(List.of(events));
    }

    private StudentActivitySummary savedSummary() {
        ArgumentCaptor<StudentActivitySummary> captor = ArgumentCaptor.forClass(StudentActivitySummary.class);
        verify(studentActivitySummaryRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Nothing new after the checkpoint: no writes and the checkpoint stays")
    void projectChallengeBatch_noNewEvents_returnsEmptyWithoutWrites() {
        // GIVEN
        givenChallengeEvents();

        // WHEN
        ProjectionBatchResult result = projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        assertEquals(ProjectionBatchResult.EMPTY, result);
        verify(projectionCheckpointRepository, never()).save(any());
        verifyNoInteractions(studentActivitySummaryRepository, studentRiskRecomputationService);
    }

    @Test
    @DisplayName("A pass and a failure count once each; the new student is reported, never evaluated in the batch")
    void projectChallengeBatch_newStudentPassAndFailure_countsBothAndReportsItAsNew() {
        // GIVEN
        givenChallengeEvents(completed("APPROVED", 9), completed("DISAPPROVE", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        ProjectionBatchResult result = projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        StudentActivitySummary summary = savedSummary();
        assertEquals(2, summary.getAttempts());
        assertEquals(1, summary.getPassed());
        assertEquals(1, summary.getFailed());
        assertEquals(NOW.minusMinutes(3), summary.getLastActivityAt());
        assertEquals(new ProjectionBatchResult(2, Map.of(KEY, true), false), result);
        verifyNoInteractions(studentRiskRecomputationService);
    }

    @Test
    @DisplayName("A student with a stored summary is reported as already evaluated")
    void projectChallengeBatch_existingSummary_incrementsAndReportsItAsKnown() {
        // GIVEN
        StudentActivitySummary existing = new StudentActivitySummary();
        existing.setCourseId("c-1");
        existing.setStudentId("u-1");
        existing.setAttempts(5);
        existing.setPassed(4);
        existing.setFailed(1);
        existing.setLastActivityAt(NOW.minusMinutes(1));
        givenChallengeEvents(completed("APPROVED", 30));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.of(existing));

        // WHEN
        ProjectionBatchResult result = projector.projectChallengeBatch(NOW, BATCH);

        // THEN: counters grow and an older event never moves the activity back
        StudentActivitySummary summary = savedSummary();
        assertEquals(6, summary.getAttempts());
        assertEquals(5, summary.getPassed());
        assertEquals(NOW.minusMinutes(1), summary.getLastActivityAt());
        assertEquals(Map.of(KEY, false), result.changedStudents());
    }

    @Test
    @DisplayName("The checkpoint moves to the last projected event in the same batch")
    void projectChallengeBatch_events_advancesCheckpointToLastEvent() {
        // GIVEN
        IngestedEvent last = completed("APPROVED", 1);
        givenChallengeEvents(completed("APPROVED", 4), last);
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        verify(projectionCheckpointRepository).save(checkpoint);
        assertEquals(last.getReceivedAt(), checkpoint.getLastReceivedAt());
        assertEquals(last.getId(), checkpoint.getLastEventRowId());
    }

    @Test
    @DisplayName("An aborted attempt only updates the last activity")
    void projectChallengeBatch_aborted_updatesActivityWithoutCounting() {
        // GIVEN
        givenChallengeEvents(event(ChallengeOutcomeParser.CHALLENGE_ABORTED,
                "{\"id_user\":\"u-1\",\"id_course\":\"c-1\",\"closure_reason\":\"ABANDONED\","
                        + "\"result\":{\"status\":null,\"completedAt\":\"" + NOW.minusMinutes(2) + "\"}}",
                2));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        StudentActivitySummary summary = savedSummary();
        assertEquals(0, summary.getAttempts());
        assertEquals(0, summary.getFailed());
        assertEquals(NOW.minusMinutes(2), summary.getLastActivityAt());
    }

    @Test
    @DisplayName("Without T02, a student seen in T03 is added to the roster once, as derived")
    void projectChallengeBatch_newStudentWithoutT02_derivesRosterEntryOnce() {
        // GIVEN
        givenChallengeEvents(completed("APPROVED", 9), completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(KEY)).thenReturn(false);

        // WHEN
        projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        ArgumentCaptor<CohortRoster> captor = ArgumentCaptor.forClass(CohortRoster.class);
        verify(cohortRosterRepository, times(1)).existsById(KEY);
        verify(cohortRosterRepository).save(captor.capture());
        assertEquals(ReadModelProjectorImpl.DERIVED_ROSTER_SOURCE, captor.getValue().getSource());
        assertEquals(NOW.minusMinutes(9), captor.getValue().getEnrolledAt());
    }

    @Test
    @DisplayName("A student already in the roster is not added again")
    void projectChallengeBatch_studentAlreadyInRoster_doesNotDerive() {
        // GIVEN
        givenChallengeEvents(completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());
        when(cohortRosterRepository.existsById(KEY)).thenReturn(true);

        // WHEN
        projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        verify(cohortRosterRepository, never()).save(any());
    }

    @Test
    @DisplayName("With T02 enabled the challenges no longer derive roster entries")
    void projectChallengeBatch_t02Enabled_doesNotDerive() {
        // GIVEN
        properties.setT02RosterEnabled(true);
        givenChallengeEvents(completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        verifyNoInteractions(cohortRosterRepository);
    }

    @Test
    @DisplayName("A full batch reports that more events may be waiting")
    void projectChallengeBatch_fullBatch_hasMore() {
        // GIVEN
        givenChallengeEvents(completed("APPROVED", 9), completed("APPROVED", 3));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        ProjectionBatchResult result = projector.projectChallengeBatch(NOW, 2);

        // THEN
        assertTrue(result.hasMore());
    }

    @Test
    @DisplayName("Without a checkpoint row it starts from the beginning, leaving out the safety lag")
    void projectChallengeBatch_noCheckpointRow_startsFromBeginningUpToSafetyLag() {
        // GIVEN
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.empty());
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any())).thenReturn(List.of());

        // WHEN
        projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        verify(ingestedEventRepository).findProjectableAfter(eq(ReadModelProjectorImpl.CHALLENGE_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                argThat(after -> EPOCH.equals(after.getLastReceivedAt())
                        && new UUID(0L, 0L).equals(after.getLastEventRowId())),
                eq(NOW.minusSeconds(5)), eq(PageRequest.of(0, BATCH)));
    }

    @Test
    @DisplayName("An id longer than the V19 column is skipped but the checkpoint still advances")
    void projectChallengeBatch_idTooLong_skipsEventAndAdvances() {
        // GIVEN
        String longId = "x".repeat(ReadModelProjectorImpl.MAX_ID_LENGTH + 1);
        givenChallengeEvents(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED,
                "{\"studentId\":\"" + longId + "\",\"courseId\":\"c-1\",\"resultado\":\"APROBADO\"}", 2));

        // WHEN
        ProjectionBatchResult result = projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        verifyNoInteractions(studentActivitySummaryRepository);
        verify(projectionCheckpointRepository).save(checkpoint);
        assertEquals(new ProjectionBatchResult(1, Map.of(), false), result);
    }

    @Test
    @DisplayName("An event with a course id longer than the V19 column does not fit")
    void fitsColumns_courseIdTooLong_returnsFalse() {
        // GIVEN
        String longCourseId = "x".repeat(ReadModelProjectorImpl.MAX_ID_LENGTH + 1);
        IngestedEvent event = event(ChallengeOutcomeParser.CHALLENGE_COMPLETED, "{}", 1);

        // WHEN / THEN
        assertFalse(ReadModelProjectorImpl.fitsColumns(longCourseId, "u-1", event));
        assertTrue(ReadModelProjectorImpl.fitsColumns("c-1", "u-1", event));
    }

    @Test
    @DisplayName("Unreadable events are skipped without failing the batch")
    void projectChallengeBatch_unreadablePayload_skipsIt() {
        // GIVEN
        givenChallengeEvents(event(ChallengeOutcomeParser.CHALLENGE_COMPLETED, "{ not json", 2));

        // WHEN
        ProjectionBatchResult result = projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        assertFalse(result.hasMore());
        assertTrue(result.changedStudents().isEmpty());
        verify(projectionCheckpointRepository).save(checkpoint);
    }

    @Test
    @DisplayName("A T02 enrollment replaces the derived entry and moves only the roster checkpoint")
    void projectRosterBatch_enrollment_replacesDerivedEntryAndMovesRosterCheckpoint() {
        // GIVEN
        CohortRoster derived = new CohortRoster("c-1", "u-1", NOW.minusDays(3),
                ReadModelProjectorImpl.DERIVED_ROSTER_SOURCE);
        IngestedEvent enrolled = enrollment(8);
        givenRosterEvents(enrolled);
        when(cohortRosterRepository.findById(KEY)).thenReturn(Optional.of(derived));

        // WHEN
        ProjectionBatchResult result = projector.projectRosterBatch(NOW, BATCH);

        // THEN
        assertEquals(new ProjectionBatchResult(1, Map.of(), false), result);
        verify(cohortRosterRepository).save(derived);
        assertEquals(ReadModelProjectorImpl.T02_ROSTER_SOURCE, derived.getSource());
        assertEquals(OffsetDateTime.of(2026, 9, 1, 0, 0, 0, 0, ZoneOffset.UTC), derived.getEnrolledAt());
        assertEquals(enrolled.getId(), rosterCheckpoint.getLastEventRowId());
        verify(projectionCheckpointRepository).save(rosterCheckpoint);
        verify(projectionCheckpointRepository, never()).lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME);
    }

    @Test
    @DisplayName("The roster reads from its own checkpoint, so enrollments received while T02 was off are projected")
    void projectRosterBatch_neverRan_readsFromTheBeginning() {
        // GIVEN
        givenRosterEvents();

        // WHEN
        ProjectionBatchResult result = projector.projectRosterBatch(NOW, BATCH);

        // THEN
        assertEquals(ProjectionBatchResult.EMPTY, result);
        verify(ingestedEventRepository).findProjectableAfter(eq(ReadModelProjectorImpl.ROSTER_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES),
                eq(rosterCheckpoint), eq(NOW.minusSeconds(5)), eq(PageRequest.of(0, BATCH)));
        verify(projectionCheckpointRepository, never()).save(any());
    }

    @Test
    @DisplayName("A full roster batch reports that more events may be waiting")
    void projectRosterBatch_fullBatch_hasMore() {
        // GIVEN
        givenRosterEvents(enrollment(8));
        when(cohortRosterRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        ProjectionBatchResult result = projector.projectRosterBatch(NOW, 1);

        // THEN
        assertTrue(result.hasMore());
    }

    @Test
    @DisplayName("A student's risk is recomputed under the challenge checkpoint lock, flagged as first evaluation")
    void recomputeStudentRisk_newStudent_locksAndPassesFirstEvaluation() {
        // GIVEN
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));

        // WHEN
        projector.recomputeStudentRisk(KEY, true, NOW);

        // THEN
        verify(studentRiskRecomputationService).recomputeStudentRisk("c-1", "u-1", NOW, true);
    }

    @Test
    @DisplayName("A course's risk is recomputed under the challenge checkpoint lock")
    void recomputeCourseRisk_course_locksAndDelegates() {
        // GIVEN
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));

        // WHEN
        projector.recomputeCourseRisk("c-1", NOW);

        // THEN
        verify(studentRiskRecomputationService).recomputeCourseRisk("c-1", NOW);
    }

    @Test
    @DisplayName("Courses come from both the activity summaries and the roster, once each and sorted")
    void coursesWithReadModel_summariesAndRoster_returnsSortedUnion() {
        // GIVEN
        when(studentActivitySummaryRepository.findDistinctCourseIds()).thenReturn(List.of("c-2", "c-1"));
        when(cohortRosterRepository.findDistinctCourseIds()).thenReturn(List.of("c-3", "c-1"));

        // WHEN
        List<String> courses = projector.coursesWithReadModel();

        // THEN
        assertEquals(List.of("c-1", "c-2", "c-3"), courses);
    }

    @Test
    @DisplayName("A challenge batch applies the platform scope before reading the read model")
    void projectChallengeBatch_anyBatch_appliesPlatformScopeFirst() {
        // GIVEN
        givenChallengeEvents(completed("APPROVED", 10));
        when(studentActivitySummaryRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectChallengeBatch(NOW, BATCH);

        // THEN
        InOrder order = inOrder(tenantContext, projectionCheckpointRepository, studentActivitySummaryRepository);
        order.verify(tenantContext).apply(ReportScope.all());
        order.verify(projectionCheckpointRepository).lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME);
        order.verify(studentActivitySummaryRepository).findById(KEY);
    }

    @Test
    @DisplayName("A roster batch applies the platform scope before reading or writing the roster")
    void projectRosterBatch_anyBatch_appliesPlatformScopeFirst() {
        // GIVEN
        givenRosterEvents(enrollment(10));
        when(cohortRosterRepository.findById(KEY)).thenReturn(Optional.empty());

        // WHEN
        projector.projectRosterBatch(NOW, BATCH);

        // THEN
        InOrder order = inOrder(tenantContext, cohortRosterRepository);
        order.verify(tenantContext).apply(ReportScope.all());
        order.verify(cohortRosterRepository).findById(KEY);
        order.verify(cohortRosterRepository).save(any(CohortRoster.class));
    }

    @Test
    @DisplayName("A student's risk is recomputed under the platform scope")
    void recomputeStudentRisk_anyStudent_appliesPlatformScopeFirst() {
        // GIVEN
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));

        // WHEN
        projector.recomputeStudentRisk(KEY, false, NOW);

        // THEN
        InOrder order = inOrder(tenantContext, studentRiskRecomputationService);
        order.verify(tenantContext).apply(ReportScope.all());
        order.verify(studentRiskRecomputationService).recomputeStudentRisk("c-1", "u-1", NOW, false);
    }

    @Test
    @DisplayName("A course's risk is recomputed under the platform scope")
    void recomputeCourseRisk_anyCourse_appliesPlatformScopeFirst() {
        // GIVEN
        when(projectionCheckpointRepository.lockByProjector(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));

        // WHEN
        projector.recomputeCourseRisk("c-1", NOW);

        // THEN
        InOrder order = inOrder(tenantContext, studentRiskRecomputationService);
        order.verify(tenantContext).apply(ReportScope.all());
        order.verify(studentRiskRecomputationService).recomputeCourseRisk("c-1", NOW);
    }

    @Test
    @DisplayName("The courses of the read model are listed under the platform scope")
    void coursesWithReadModel_anyCourse_appliesPlatformScopeFirst() {
        // GIVEN
        when(studentActivitySummaryRepository.findDistinctCourseIds()).thenReturn(List.of("c-1"));
        when(cohortRosterRepository.findDistinctCourseIds()).thenReturn(List.of());

        // WHEN
        projector.coursesWithReadModel();

        // THEN
        InOrder order = inOrder(tenantContext, studentActivitySummaryRepository);
        order.verify(tenantContext).apply(ReportScope.all());
        order.verify(studentActivitySummaryRepository).findDistinctCourseIds();
    }

    @Test
    @DisplayName("Reading the oldest waiting event needs no scope: it touches no table with RLS")
    void oldestUnprojectedEvent_anyTheme_appliesNoScope() {
        // GIVEN
        when(projectionCheckpointRepository.findById(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any())).thenReturn(List.of());

        // WHEN
        projector.oldestUnprojectedEvent("T03", NOW);

        // THEN
        verifyNoInteractions(tenantContext);
    }

    @Test
    @DisplayName("Skipping moves the projection past exactly its next event")
    void skipNextEvent_eventWaiting_movesCheckpointPastIt() {
        // GIVEN
        IngestedEvent failing = completed("APPROVED", 4);
        givenChallengeEvents(failing);

        // WHEN
        Optional<String> skipped = projector.skipNextEvent(ReadModelProjectorImpl.PROJECTOR_NAME, NOW);

        // THEN
        assertEquals(Optional.of("evt-4"), skipped);
        verify(ingestedEventRepository).findProjectableAfter(eq(ReadModelProjectorImpl.CHALLENGE_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(checkpoint), eq(NOW.minusSeconds(5)), eq(PageRequest.of(0, 1)));
        assertEquals(failing.getId(), checkpoint.getLastEventRowId());
        verify(projectionCheckpointRepository).save(checkpoint);
        verifyNoInteractions(studentActivitySummaryRepository);
    }

    @Test
    @DisplayName("Skipping with nothing waiting leaves the checkpoint as it is")
    void skipNextEvent_nothingWaiting_returnsEmpty() {
        // GIVEN
        givenRosterEvents();

        // WHEN
        Optional<String> skipped = projector.skipNextEvent(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME, NOW);

        // THEN
        assertTrue(skipped.isEmpty());
        verify(projectionCheckpointRepository, never()).save(any());
    }

    @Test
    @DisplayName("An unknown projection name is rejected before touching any checkpoint")
    void skipNextEvent_unknownProjector_throws() {
        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> projector.skipNextEvent("unknown", NOW));
        verifyNoInteractions(projectionCheckpointRepository, ingestedEventRepository);
    }

    @Test
    @DisplayName("A T03 event waiting after the checkpoint dates how far behind the read model is")
    void oldestUnprojectedEvent_t03EventWaiting_returnsItsReceivedAt() {
        // GIVEN
        IngestedEvent waiting = completed("APPROVED", 20);
        when(projectionCheckpointRepository.findById(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any()))
                .thenReturn(List.of(waiting));

        // WHEN
        Optional<OffsetDateTime> oldest = projector.oldestUnprojectedEvent("T03", NOW);

        // THEN
        assertEquals(Optional.of(NOW.minusMinutes(20)), oldest);
        verify(ingestedEventRepository).findProjectableAfter(eq(ReadModelProjectorImpl.CHALLENGE_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                eq(checkpoint), eq(NOW), eq(PageRequest.of(0, 1)));
        verify(projectionCheckpointRepository, never()).lockByProjector(any());
    }

    @Test
    @DisplayName("A projection that caught up has nothing waiting")
    void oldestUnprojectedEvent_caughtUp_isEmpty() {
        // GIVEN
        when(projectionCheckpointRepository.findById(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any())).thenReturn(List.of());

        // WHEN
        Optional<OffsetDateTime> oldest = projector.oldestUnprojectedEvent("T03", NOW);

        // THEN
        assertTrue(oldest.isEmpty());
    }

    @Test
    @DisplayName("Without a checkpoint row every ingested event counts as waiting")
    void oldestUnprojectedEvent_noCheckpointRow_readsFromTheBeginning() {
        // GIVEN
        when(projectionCheckpointRepository.findById(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.empty());
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any())).thenReturn(List.of());

        // WHEN
        projector.oldestUnprojectedEvent("T03", NOW);

        // THEN
        verify(ingestedEventRepository).findProjectableAfter(eq(ReadModelProjectorImpl.CHALLENGE_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.CHALLENGE_EVENT_TYPES),
                argThat(from -> EPOCH.isEqual(from.getLastReceivedAt())), eq(NOW), eq(PageRequest.of(0, 1)));
    }

    @Test
    @DisplayName("With the T02 roster on, a waiting enrollment is read from the roster checkpoint")
    void oldestUnprojectedEvent_t02RosterEnabled_readsRosterProjection() {
        // GIVEN
        properties.setT02RosterEnabled(true);
        when(projectionCheckpointRepository.findById(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME))
                .thenReturn(Optional.of(rosterCheckpoint));
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any()))
                .thenReturn(List.of(enrollment(7)));

        // WHEN
        Optional<OffsetDateTime> oldest = projector.oldestUnprojectedEvent("T02", NOW);

        // THEN
        assertEquals(Optional.of(NOW.minusMinutes(7)), oldest);
        verify(ingestedEventRepository).findProjectableAfter(eq(ReadModelProjectorImpl.ROSTER_SOURCE_TEAM),
                eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES),
                eq(rosterCheckpoint), eq(NOW), eq(PageRequest.of(0, 1)));
    }

    @Test
    @DisplayName("With the T02 roster off, T02 does not feed the read model and nothing is read")
    void oldestUnprojectedEvent_t02RosterDisabled_isEmptyWithoutReads() {
        // GIVEN
        properties.setT02RosterEnabled(false);

        // WHEN
        Optional<OffsetDateTime> oldest = projector.oldestUnprojectedEvent("T02", NOW);

        // THEN
        assertTrue(oldest.isEmpty());
        verifyNoInteractions(projectionCheckpointRepository, ingestedEventRepository);
    }

    @Test
    @DisplayName("A theme that no projection reads has nothing waiting")
    void oldestUnprojectedEvent_themeNotProjected_isEmptyWithoutReads() {
        // GIVEN
        String themeWithoutProjection = "T08";

        // WHEN
        Optional<OffsetDateTime> oldest = projector.oldestUnprojectedEvent(themeWithoutProjection, NOW);

        // THEN
        assertTrue(oldest.isEmpty());
        verifyNoInteractions(projectionCheckpointRepository, ingestedEventRepository);
    }

    @Test
    @DisplayName("A theme declared in lower case matches its projection")
    void oldestUnprojectedEvent_lowerCaseTheme_matchesItsProjection() {
        // GIVEN
        when(projectionCheckpointRepository.findById(ReadModelProjectorImpl.PROJECTOR_NAME))
                .thenReturn(Optional.of(checkpoint));
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any()))
                .thenReturn(List.of(completed("APPROVED", 3)));

        // WHEN
        Optional<OffsetDateTime> oldest = projector.oldestUnprojectedEvent("t03", NOW);

        // THEN
        assertEquals(Optional.of(NOW.minusMinutes(3)), oldest);
    }

    @Test
    @DisplayName("With the T02 roster off, only T03 feeds the read model")
    void sourceTeams_rosterDisabled_isOnlyT03() {
        // GIVEN
        properties.setT02RosterEnabled(false);

        // WHEN
        List<String> sources = projector.sourceTeams();

        // THEN
        assertEquals(List.of("T03"), sources);
    }

    @Test
    @DisplayName("With the T02 roster on, T03 and T02 feed the read model")
    void sourceTeams_rosterEnabled_isT03AndT02() {
        // GIVEN
        properties.setT02RosterEnabled(true);

        // WHEN
        List<String> sources = projector.sourceTeams();

        // THEN
        assertEquals(List.of("T03", "T02"), sources);
    }

    @Test
    @DisplayName("Each projection reads only its own team")
    void sourceTeams_projection_isItsTeam() {
        // WHEN & THEN
        assertEquals(Map.of(ReadModelProjectorImpl.PROJECTOR_NAME, "T03",
                ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME, "T02"), ReadModelProjectorImpl.SOURCE_TEAMS);
    }

    @Test
    @DisplayName("Skipping an event of the roster projection reads only T02 events")
    void skipNextEvent_rosterProjection_readsT02() {
        // GIVEN
        when(ingestedEventRepository.findProjectableAfter(any(), any(), any(), any(), any())).thenReturn(List.of());

        // WHEN
        projector.skipNextEvent(ReadModelProjectorImpl.ROSTER_PROJECTOR_NAME, NOW);

        // THEN
        verify(ingestedEventRepository).findProjectableAfter(eq("T02"),
                eq(ReadModelProjectorImpl.ROSTER_EVENT_TYPES), any(), any(), any());
    }

    @Test
    @DisplayName("countVerdict: NONE leaves the counters unchanged (activity only)")
    void countVerdict_none_leavesCountersUnchanged() {
        // GIVEN
        StudentActivitySummary summary = new StudentActivitySummary();

        // WHEN
        ReadModelProjectorImpl.countVerdict(summary, ChallengeVerdict.NONE);

        // THEN
        assertEquals(0, summary.getAttempts());
        assertEquals(0, summary.getPassed());
        assertEquals(0, summary.getFailed());
    }

    @Test
    @DisplayName("countVerdict: APPROVED adds one attempt and one pass")
    void countVerdict_approved_incrementsAttemptsAndPassed() {
        // GIVEN
        StudentActivitySummary summary = new StudentActivitySummary();

        // WHEN
        ReadModelProjectorImpl.countVerdict(summary, ChallengeVerdict.APPROVED);

        // THEN
        assertEquals(1, summary.getAttempts());
        assertEquals(1, summary.getPassed());
        assertEquals(0, summary.getFailed());
    }

    @Test
    @DisplayName("countVerdict: DISAPPROVED adds one attempt and one failure")
    void countVerdict_disapproved_incrementsAttemptsAndFailed() {
        // GIVEN
        StudentActivitySummary summary = new StudentActivitySummary();

        // WHEN
        ReadModelProjectorImpl.countVerdict(summary, ChallengeVerdict.DISAPPROVED);

        // THEN
        assertEquals(1, summary.getAttempts());
        assertEquals(0, summary.getPassed());
        assertEquals(1, summary.getFailed());
    }

    @Test
    @DisplayName("eventTypesOf: an unknown projection is rejected")
    void eventTypesOf_unknownProjector_throwsIllegalArgument() {
        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> ReadModelProjectorImpl.eventTypesOf("nope"));
    }
}
