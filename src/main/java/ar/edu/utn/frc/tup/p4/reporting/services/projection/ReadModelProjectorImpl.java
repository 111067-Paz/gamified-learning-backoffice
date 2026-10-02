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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cohort read model projector (#305). Each batch, its counters, the derived
 * roster, the risk recomputation and the checkpoints commit together, so an
 * event is counted exactly once even if a run fails halfway.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReadModelProjectorImpl implements ReadModelProjector {

    /** Name of the T03 challenge projection (V26 seed). */
    static final String PROJECTOR_NAME = "cohort-read-model";

    /**
     * Name of the T02 roster projection (V26 seed). It keeps its own position
     * so that turning t02-roster-enabled on later still projects the
     * enrollments received while it was off.
     */
    static final String ROSTER_PROJECTOR_NAME = "cohort-roster";

    /** Event types of the challenge projection. */
    static final List<String> CHALLENGE_EVENT_TYPES =
            List.of(ChallengeOutcomeParser.CHALLENGE_COMPLETED, ChallengeOutcomeParser.CHALLENGE_ABORTED);

    /** Event types of the roster projection. */
    static final List<String> ROSTER_EVENT_TYPES = List.of(RosterEnrollmentParser.ROSTER_UPDATED);

    /** Roster source of the students seen in T03 while T02 does not feed it. */
    static final String DERIVED_ROSTER_SOURCE = "T03_DERIVED";

    /** Roster source of the enrollments published by T02. */
    static final String T02_ROSTER_SOURCE = "T02_SYNC";

    /** Column length of course and student ids in V19. */
    static final int MAX_ID_LENGTH = 64;

    /** Append-only store of the ingested events. */
    private final IngestedEventRepository ingestedEventRepository;

    /** Position of this projector. */
    private final ProjectionCheckpointRepository projectionCheckpointRepository;

    /** Activity counters per student and course (V19). */
    private final StudentActivitySummaryRepository studentActivitySummaryRepository;

    /** Enrolled students per course (V19). */
    private final CohortRosterRepository cohortRosterRepository;

    /** Reader of the T03 challenge events. */
    private final ChallengeOutcomeParser challengeOutcomeParser;

    /** Reader of the T02 roster events. */
    private final RosterEnrollmentParser rosterEnrollmentParser;

    /** Risk classification of #304, run for every student that changed. */
    private final StudentRiskRecomputationService studentRiskRecomputationService;

    /** Settings of this projector. */
    private final ReadModelProjectionProperties properties;

    /**
     * Projects the next batch after each checkpoint: the T02 roster first
     * (only with t02-roster-enabled), then the T03 challenges.
     *
     * @param now instant of the run
     * @return what was projected, adding up both projections
     */
    @Override
    @Transactional
    public ProjectionBatchResult projectNextBatch(OffsetDateTime now) {
        OffsetDateTime receivedUntil = now.minus(Duration.ofMillis(properties.getSafetyLagMs()));
        int rosterEvents = properties.isT02RosterEnabled() ? projectRosterBatch(receivedUntil) : 0;
        ProjectionBatchResult challenges = projectChallengeBatch(receivedUntil, now);
        if (rosterEvents == 0) {
            return challenges;
        }
        return new ProjectionBatchResult(rosterEvents + challenges.projectedEvents(),
                challenges.affectedStudents(), rosterEvents == properties.getBatchSize() || challenges.hasMore());
    }

    /**
     * Projects the next T02 enrollments after the roster checkpoint.
     *
     * @param receivedUntil latest receivedAt to read
     * @return number of events read
     */
    private int projectRosterBatch(OffsetDateTime receivedUntil) {
        ProjectionCheckpoint checkpoint = lockCheckpoint(ROSTER_PROJECTOR_NAME);
        List<IngestedEvent> events = nextEvents(checkpoint, ROSTER_EVENT_TYPES, receivedUntil);
        for (IngestedEvent event : events) {
            rosterEnrollmentParser.parse(event)
                    .filter(enrollment -> fitsColumns(enrollment.courseId(), enrollment.studentId(), event))
                    .ifPresent(this::enroll);
        }
        moveCheckpoint(checkpoint, events);
        return events.size();
    }

    /**
     * Projects the next T03 challenge outcomes after the challenge checkpoint
     * and recomputes the risk of every student that changed.
     *
     * @param receivedUntil latest receivedAt to read
     * @param now instant of the run, used to recompute the risk
     * @return what was projected
     */
    private ProjectionBatchResult projectChallengeBatch(OffsetDateTime receivedUntil, OffsetDateTime now) {
        ProjectionCheckpoint checkpoint = lockCheckpoint(PROJECTOR_NAME);
        List<IngestedEvent> events = nextEvents(checkpoint, CHALLENGE_EVENT_TYPES, receivedUntil);
        if (events.isEmpty()) {
            return ProjectionBatchResult.EMPTY;
        }

        Map<CohortStudentId, StudentActivitySummary> summaries = new LinkedHashMap<>();
        Set<CohortStudentId> rosterChecked = new HashSet<>();
        for (IngestedEvent event : events) {
            challengeOutcomeParser.parse(event)
                    .filter(outcome -> fitsColumns(outcome.courseId(), outcome.studentId(), event))
                    .ifPresent(outcome -> apply(outcome, summaries, rosterChecked));
        }
        for (StudentActivitySummary summary : summaries.values()) {
            studentActivitySummaryRepository.save(summary);
            studentRiskRecomputationService.recomputeStudentRisk(
                    summary.getCourseId(), summary.getStudentId(), now);
        }
        moveCheckpoint(checkpoint, events);
        return new ProjectionBatchResult(events.size(), summaries.size(),
                events.size() == properties.getBatchSize());
    }

    /**
     * Locks a projection's position until the transaction ends.
     *
     * @param projector the projection name
     * @return its checkpoint, or the initial one when the row is missing
     */
    private ProjectionCheckpoint lockCheckpoint(String projector) {
        return projectionCheckpointRepository.lockByProjector(projector)
                .orElseGet(() -> ProjectionCheckpoint.initial(projector));
    }

    /**
     * Next batch of events of the given types after a checkpoint.
     *
     * @param checkpoint the projection's position
     * @param eventTypes the event types it reads
     * @param receivedUntil latest receivedAt to read
     * @return the events, oldest first
     */
    private List<IngestedEvent> nextEvents(ProjectionCheckpoint checkpoint, List<String> eventTypes,
            OffsetDateTime receivedUntil) {
        return ingestedEventRepository.findProjectableAfter(eventTypes, checkpoint.getLastReceivedAt(),
                checkpoint.getLastEventRowId(), receivedUntil, PageRequest.of(0, properties.getBatchSize()));
    }

    /**
     * Moves a checkpoint to the last event of the batch, if there is one.
     *
     * @param checkpoint the projection's position
     * @param events the batch, oldest first
     */
    private void moveCheckpoint(ProjectionCheckpoint checkpoint, List<IngestedEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        IngestedEvent last = events.get(events.size() - 1);
        checkpoint.setLastReceivedAt(last.getReceivedAt());
        checkpoint.setLastEventRowId(last.getId());
        projectionCheckpointRepository.save(checkpoint);
    }

    /**
     * Adds a challenge outcome to the student's counters.
     *
     * @param outcome the normalized outcome
     * @param summaries summaries touched by the batch, by student
     * @param rosterChecked students whose roster entry was already checked
     */
    private void apply(ChallengeOutcome outcome, Map<CohortStudentId, StudentActivitySummary> summaries,
            Set<CohortStudentId> rosterChecked) {
        CohortStudentId key = new CohortStudentId(outcome.courseId(), outcome.studentId());
        StudentActivitySummary summary = summaries.computeIfAbsent(key, this::loadOrCreate);
        countVerdict(summary, outcome.verdict());
        OffsetDateTime completedAt = outcome.completedAt();
        if (completedAt != null
                && (summary.getLastActivityAt() == null || completedAt.isAfter(summary.getLastActivityAt()))) {
            summary.setLastActivityAt(completedAt);
        }
        if (!properties.isT02RosterEnabled() && rosterChecked.add(key)) {
            deriveRosterEntry(key, completedAt);
        }
    }

    /**
     * Counts the verdict; an attempt without verdict is activity only.
     *
     * @param summary the student's counters
     * @param verdict how the attempt counts
     */
    static void countVerdict(StudentActivitySummary summary, ChallengeVerdict verdict) {
        if (verdict == ChallengeVerdict.APPROVED) {
            summary.setAttempts(summary.getAttempts() + 1);
            summary.setPassed(summary.getPassed() + 1);
        } else if (verdict == ChallengeVerdict.DISAPPROVED) {
            summary.setAttempts(summary.getAttempts() + 1);
            summary.setFailed(summary.getFailed() + 1);
        }
    }

    /**
     * Current counters of a student, or empty ones for a new student.
     *
     * @param key course and student
     * @return the summary to update
     */
    private StudentActivitySummary loadOrCreate(CohortStudentId key) {
        return studentActivitySummaryRepository.findById(key).orElseGet(() -> {
            StudentActivitySummary summary = new StudentActivitySummary();
            summary.setCourseId(key.getCourseId());
            summary.setStudentId(key.getStudentId());
            return summary;
        });
    }

    /**
     * Enrolls a student seen in T03 when the roster does not have them yet.
     *
     * @param key course and student
     * @param seenAt when the student was first seen, used as enrollment date
     */
    private void deriveRosterEntry(CohortStudentId key, OffsetDateTime seenAt) {
        if (!cohortRosterRepository.existsById(key)) {
            cohortRosterRepository.save(
                    new CohortRoster(key.getCourseId(), key.getStudentId(), seenAt, DERIVED_ROSTER_SOURCE));
        }
    }

    /**
     * Records a T02 enrollment; it replaces a derived entry of the same student.
     *
     * @param enrollment the enrollment
     */
    private void enroll(RosterEnrollment enrollment) {
        CohortStudentId key = new CohortStudentId(enrollment.courseId(), enrollment.studentId());
        CohortRoster entry = cohortRosterRepository.findById(key)
                .orElseGet(() -> new CohortRoster(key.getCourseId(), key.getStudentId(), null, null));
        entry.setEnrolledAt(enrollment.enrolledAt());
        entry.setSource(T02_ROSTER_SOURCE);
        cohortRosterRepository.save(entry);
    }

    /**
     * Rejects ids longer than the V19 columns, which would fail every retry.
     *
     * @param courseId the course id
     * @param studentId the student id
     * @param event the event, for the log
     * @return true when both ids fit
     */
    static boolean fitsColumns(String courseId, String studentId, IngestedEvent event) {
        if (courseId.length() > MAX_ID_LENGTH || studentId.length() > MAX_ID_LENGTH) {
            log.warn("Skipping {} eventId={}: id longer than {} characters",
                    event.getEventType(), event.getEventId(), MAX_ID_LENGTH);
            return false;
        }
        return true;
    }
}
