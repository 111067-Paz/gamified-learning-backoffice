package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.CohortRosterDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ManualAlert;
import ar.edu.utn.frc.tup.p4.reporting.entities.ManualAlertRecipients;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ManualAlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualAlertService;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualNoticeService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Default {@link ManualAlertService}: the alert, its notices and their outbox
 * events share one transaction, so a failure leaves nothing and sends nothing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManualAlertServiceImpl implements ManualAlertService {

    /** Actor stored when the security context carries no name. */
    private static final String DEFAULT_ACTOR = "system";

    /** Prefix of the idempotency key of each student notice. */
    private static final String NOTICE_KEY_PREFIX = "manual-alert-";

    /** Separator between the alert and the student in a notice key. */
    private static final String NOTICE_KEY_STUDENT = "-student-";

    /** Repository of manual alerts. */
    private final ManualAlertRepository manualAlertRepository;

    /** Sends each student notice through the outbox (S3-31). */
    private final ManualNoticeService manualNoticeService;

    /** Roster of the course, to resolve and check recipients. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /** Applies the caller's course scope (403 for a course a professor does not teach). */
    private final ReportScopeResolver reportScopeResolver;

    /** Maps alerts to their response. */
    private final ModelMapper modelMapper;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ManualAlertResponseDto create(final ManualAlertRequestDto request, final String idempotencyKey) {
        final String key = requireIdempotencyKey(idempotencyKey);
        final String courseId = request.getCourseId().trim();
        reportScopeResolver.resolve(courseId);

        final Optional<ManualAlert> existing = manualAlertRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return toResponse(existing.get(), true);
        }

        final List<UUID> students = resolveRecipients(request, courseId);
        final ManualAlert alert = newAlert(request, key, courseId, students.size());
        if (manualAlertRepository.insertIfAbsent(alert) == 0) {
            final ManualAlert stored = manualAlertRepository.findByIdempotencyKey(key)
                    .orElseThrow(() -> new IllegalStateException("Manual alert not found for existing key"));
            return toResponse(stored, true);
        }

        for (UUID studentId : students) {
            final ManualNoticeRequestDto notice = ManualNoticeRequestDto.builder()
                    .courseId(courseId)
                    .studentId(studentId)
                    .reason(alert.getMessage())
                    .build();
            manualNoticeService.notify(notice, NOTICE_KEY_PREFIX + alert.getId() + NOTICE_KEY_STUDENT + studentId,
                    alert.getCreatedBy());
        }
        return toResponse(alert, false);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<ManualAlertResponseDto> list(final String courseId) {
        final String course = courseId == null || courseId.isBlank() ? null : courseId.trim();
        reportScopeResolver.resolve(course);
        final List<ManualAlert> alerts = course == null
                ? manualAlertRepository.findAllByOrderByCreatedAtDesc()
                : manualAlertRepository.findByCourseIdOrderByCreatedAtDesc(course);
        return alerts.stream().map(alert -> toResponse(alert, false)).toList();
    }

    private String requireIdempotencyKey(final String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("The Idempotency-Key header is mandatory");
        }
        final String key = idempotencyKey.trim();
        if (key.length() > ManualAlert.IDEMPOTENCY_KEY_MAX_LENGTH) {
            throw new IllegalArgumentException("The Idempotency-Key header must contain at most "
                    + ManualAlert.IDEMPOTENCY_KEY_MAX_LENGTH + " characters");
        }
        return key;
    }

    /**
     * Resolves the recipients: the roster, or the chosen students it holds.
     *
     * @param request the alert request
     * @param courseId trimmed course identifier
     * @return the distinct students to notify, never empty
     */
    private List<UUID> resolveRecipients(final ManualAlertRequestDto request, final String courseId) {
        final List<UUID> chosen = request.getStudentIds() == null
                ? List.of()
                : request.getStudentIds().stream().filter(Objects::nonNull).distinct().toList();
        if (request.getRecipients() == ManualAlertRecipients.SELECTED) {
            if (chosen.isEmpty()) {
                throw new IllegalArgumentException("student_ids must name at least one student when "
                        + "recipients is SELECTED");
            }
            for (UUID studentId : chosen) {
                if (!cohortSummaryQuery.isStudentEnrolled(courseId, studentId.toString())) {
                    throw new IllegalArgumentException("Student " + studentId + " is not enrolled in course "
                            + courseId);
                }
            }
            return chosen;
        }
        if (!chosen.isEmpty()) {
            throw new IllegalArgumentException("student_ids must be empty when recipients is ALL_COURSE");
        }
        final List<UUID> roster = cohortSummaryQuery.getCohortRoster(courseId).stream()
                .map(CohortRosterDto::getStudentId)
                .map(this::parseStudentId)
                .flatMap(Optional::stream)
                .distinct()
                .toList();
        if (roster.isEmpty()) {
            throw new IllegalArgumentException("Course " + courseId + " has no enrolled students to notify");
        }
        return roster;
    }

    private Optional<UUID> parseStudentId(final String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(rawId.trim()));
        } catch (IllegalArgumentException ex) {
            log.warn("Skipping a roster student whose id is not a UUID: {}", rawId);
            return Optional.empty();
        }
    }

    private ManualAlert newAlert(final ManualAlertRequestDto request, final String key, final String courseId,
                                 final int noticesCount) {
        final ManualAlert alert = new ManualAlert();
        alert.setId(UUID.randomUUID());
        alert.setIdempotencyKey(key);
        alert.setCourseId(courseId);
        alert.setTitle(request.getTitle().trim());
        alert.setMessage(request.getMessage().trim());
        alert.setRecipients(request.getRecipients());
        alert.setNoticesCount(noticesCount);
        alert.setCreatedBy(currentActor());
        alert.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return alert;
    }

    private String currentActor() {
        final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return DEFAULT_ACTOR;
        }
        final String name = auth.getName().trim();
        return name.length() > ManualAlert.IDENTIFIER_LENGTH ? name.substring(0, ManualAlert.IDENTIFIER_LENGTH) : name;
    }

    private ManualAlertResponseDto toResponse(final ManualAlert alert, final boolean replayed) {
        final ManualAlertResponseDto response = modelMapper.map(alert, ManualAlertResponseDto.class);
        response.setReplayed(replayed);
        return response;
    }
}
