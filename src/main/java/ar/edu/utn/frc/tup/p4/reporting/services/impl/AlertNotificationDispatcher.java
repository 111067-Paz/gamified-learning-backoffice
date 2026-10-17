package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertNotificationRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualNoticeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Dispatches student notices and resolves affected students for alerts (S3-28).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AlertNotificationDispatcher {

    /** Default fallback actor identifier when unauthenticated. */
    private static final String DEFAULT_ACTOR = "system";

    /** Default course fallback when alert has no course id. */
    private static final String GLOBAL_COURSE = "GLOBAL";

    /** Prefix for alert notification reason fallback. */
    private static final String REASON_PREFIX = "Alerta de riesgo academico: ";

    /** Idempotency key prefix for student notices. */
    private static final String KEY_PREFIX = "alert-";

    /** Key student separator. */
    private static final String KEY_STUDENT_SEP = "-student-";

    /** Query port for cohort student rosters and academic risk summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /** Optional service dispatching manual student notices (S3-28 / S3-31). */
    private final Optional<ManualNoticeService> manualNoticeService;

    /**
     * Resolves affected students, dispatches notices, and updates alert fields.
     *
     * @param alert alert entity to notify
     * @param request notification request with optional student IDs and reason
     * @return count of dispatched notices
     */
    public int dispatchAlertNotifications(final Alert alert,
                                          final AlertNotificationRequestDto request) {
        final List<UUID> targetStudentIds = resolveTargetStudents(alert, request);
        if (targetStudentIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No affected students found to notify for alert " + alert.getId());
        }

        final String reason = resolveReason(alert, request);
        final String actorId = resolveCurrentActor();
        final int dispatchedCount = sendNotices(alert, targetStudentIds, reason, actorId);

        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        alert.setNotifiedAt(now);
        alert.setNotifiedBy(actorId);

        return dispatchedCount;
    }

    /**
     * Resolves target students either from explicit list or cohort query.
     *
     * @param alert alert entity
     * @param request notification payload
     * @return list of distinct student UUIDs
     */
    private List<UUID> resolveTargetStudents(final Alert alert,
                                             final AlertNotificationRequestDto request) {
        final List<UUID> explicitIds = extractExplicitStudentIds(request);
        if (!explicitIds.isEmpty()) {
            return explicitIds;
        }
        return resolveCohortStudents(alert);
    }

    /**
     * Extracts and sanitizes explicit student IDs from request.
     *
     * @param request notification request
     * @return distinct non-null student UUIDs
     */
    private List<UUID> extractExplicitStudentIds(final AlertNotificationRequestDto request) {
        if (request == null || request.getStudentIds() == null || request.getStudentIds().isEmpty()) {
            return List.of();
        }
        return request.getStudentIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * Resolves students from cohort summary query based on alert indicator.
     *
     * @param alert alert entity
     * @return list of student UUIDs
     */
    private List<UUID> resolveCohortStudents(final Alert alert) {
        if (cohortSummaryQuery == null || alert.getCourseId() == null || alert.getCourseId().isBlank()) {
            return List.of();
        }
        final List<StudentActivitySummaryDto> summaries =
                cohortSummaryQuery.getCohortSummary(alert.getCourseId());
        if (summaries == null || summaries.isEmpty()) {
            return List.of();
        }
        return filterStudentsByIndicator(alert.getIndicator(), summaries);
    }

    /**
     * Filters student summaries by alert indicator.
     *
     * @param indicator alert indicator
     * @param summaries student activity summaries
     * @return student UUIDs matching indicator criteria
     */
    private List<UUID> filterStudentsByIndicator(final AlertIndicator indicator,
                                                 final List<StudentActivitySummaryDto> summaries) {
        if (indicator == AlertIndicator.HIGH_RISK_STUDENTS_RATE) {
            return filterHighRiskStudents(summaries);
        }
        if (indicator == AlertIndicator.FAILURE_RATE) {
            return filterFailedStudents(summaries);
        }
        return List.of();
    }

    /**
     * Filters students classified with RED risk level.
     *
     * @param summaries cohort activity summaries
     * @return student UUIDs in high risk
     */
    private List<UUID> filterHighRiskStudents(final List<StudentActivitySummaryDto> summaries) {
        return summaries.stream()
                .filter(s -> s.getRiskLevel() == RiskLevel.RED)
                .map(s -> parseStudentUuid(s.getStudentId()))
                .flatMap(Optional::stream)
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * Filters students with one or more failed challenges.
     *
     * @param summaries cohort activity summaries
     * @return student UUIDs with failures
     */
    private List<UUID> filterFailedStudents(final List<StudentActivitySummaryDto> summaries) {
        return summaries.stream()
                .filter(s -> s.getChallengesFailed() != null && s.getChallengesFailed() > 0)
                .map(s -> parseStudentUuid(s.getStudentId()))
                .flatMap(Optional::stream)
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * Parses a raw string student identifier into a UUID.
     *
     * @param rawId raw string representation of UUID
     * @return optional containing UUID if valid, empty otherwise
     */
    private Optional<UUID> parseStudentUuid(final String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(rawId.trim()));
        } catch (IllegalArgumentException ex) {
            log.warn("Invalid student UUID in cohort summary: {}", rawId);
            return Optional.empty();
        }
    }

    /**
     * Dispatches notices through ManualNoticeService.
     * @param alert alert triggering notifications
     * @param studentIds target student UUIDs
     * @param reason notification reason
     * @param actorId current actor
     * @return count of dispatched notices
     */
    private int sendNotices(final Alert alert,
                            final List<UUID> studentIds,
                            final String reason,
                            final String actorId) {
        if (manualNoticeService.isEmpty()) {
            log.warn("ManualNoticeService bean is not available; recording timestamp without outbox dispatch");
            return studentIds.size();
        }

        final ManualNoticeService noticeService = manualNoticeService.get();
        final String courseId = alert.getCourseId() != null ? alert.getCourseId() : GLOBAL_COURSE;
        int count = 0;
        for (UUID studentId : studentIds) {
            final String idempotencyKey = KEY_PREFIX + alert.getId() + KEY_STUDENT_SEP + studentId;
            final ManualNoticeRequestDto noticeReq = ManualNoticeRequestDto.builder()
                    .courseId(courseId)
                    .studentId(studentId)
                    .reason(reason)
                    .build();
            noticeService.notify(noticeReq, idempotencyKey, actorId);
            count++;
        }
        return count;
    }

    /**
     * Resolves notification reason, truncating to maximum length if needed.
     *
     * @param alert alert entity
     * @param request notification payload
     * @return sanitized reason string
     */
    private String resolveReason(final Alert alert,
                                 final AlertNotificationRequestDto request) {
        if (request != null && request.getReason() != null && !request.getReason().isBlank()) {
            return truncate(request.getReason().trim());
        }
        if (alert.getDetails() != null && !alert.getDetails().isBlank()) {
            return truncate(alert.getDetails().trim());
        }
        return REASON_PREFIX + alert.getIndicator();
    }

    /**
     * Truncates text to maximum allowed reason length.
     *
     * @param text input text
     * @return truncated text
     */
    private String truncate(final String text) {
        return text.length() > AlertNotificationRequestDto.REASON_MAX_LENGTH
                ? text.substring(0, AlertNotificationRequestDto.REASON_MAX_LENGTH)
                : text;
    }

    /**
     * Extracts username of current authenticated actor or falls back to system.
     *
     * @return actor identifier
     */
    private String resolveCurrentActor() {
        final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null && !auth.getName().isBlank()) {
            return auth.getName().trim();
        }
        return DEFAULT_ACTOR;
    }
}
