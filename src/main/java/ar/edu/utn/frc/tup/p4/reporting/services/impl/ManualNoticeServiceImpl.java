package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.reporting.dtos.events.ManualStudentNoticeRequestedPayloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeResultDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.NoticeDispatch;
import ar.edu.utn.frc.tup.p4.reporting.repositories.NoticeDispatchRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualNoticeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Default {@link ManualNoticeService} implementation with transactional outbox.
 */
@Service
@RequiredArgsConstructor
public class ManualNoticeServiceImpl implements ManualNoticeService {

    /** Notification topic in contracts. */
    private static final String NOTICE_TOPIC = "notifications.events";

    /** Event type routed by notifications service. */
    private static final String EVENT_TYPE = "MANUAL_STUDENT_NOTICE_REQUESTED";

    /** Aggregate name for outbox message. */
    private static final String AGGREGATE_TYPE = "NoticeDispatch";

    /** Source tag carried in payload. */
    private static final String SOURCE = "backoffice-service";

    /** Repository for notice dispatches. */
    private final NoticeDispatchRepository noticeDispatchRepository;

    /** Transactional outbox for emitting domain events. */
    private final DomainEventOutbox domainEventOutbox;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ManualNoticeResultDto notify(ManualNoticeRequestDto request, String idempotencyKey,
                                        String actorId) {
        validate(request, idempotencyKey, actorId);

        String trimmedKey = idempotencyKey.trim();
        return noticeDispatchRepository.findByIdempotencyKey(trimmedKey)
                .map(notice -> toResult(notice, true))
                .orElseGet(() -> createNotice(request, trimmedKey, actorId.trim()));
    }

    private ManualNoticeResultDto createNotice(ManualNoticeRequestDto request, String idempotencyKey,
                                               String actorId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        NoticeDispatch notice = new NoticeDispatch();
        notice.setId(UUID.randomUUID());
        notice.setIdempotencyKey(idempotencyKey);
        notice.setCourseId(request.getCourseId().trim());
        notice.setStudentId(request.getStudentId());
        notice.setReason(request.getReason().trim());
        notice.setRequestedBy(actorId);
        notice.setCreatedAt(now);
        noticeDispatchRepository.save(notice);

        domainEventOutbox.append(OutboxEventRequestDto.builder()
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(notice.getStudentId().toString())
                .partitionKey(notice.getStudentId().toString())
                .eventType(EVENT_TYPE)
                .payload(payloadOf(notice))
                .topic(NOTICE_TOPIC)
                .build());

        return toResult(notice, false);
    }

    private ManualStudentNoticeRequestedPayloadDto payloadOf(NoticeDispatch notice) {
        return ManualStudentNoticeRequestedPayloadDto.builder()
                .courseId(notice.getCourseId())
                .studentId(notice.getStudentId())
                .reason(notice.getReason())
                .requestedBy(notice.getRequestedBy())
                .source(SOURCE)
                .build();
    }

    private void validate(ManualNoticeRequestDto request, String idempotencyKey, String actorId) {
        if (request == null) {
            throw new IllegalArgumentException("The notice request must not be null");
        }
        if (request.getCourseId() == null || request.getCourseId().isBlank()) {
            throw new IllegalArgumentException("The course_id is mandatory");
        }
        if (request.getStudentId() == null) {
            throw new IllegalArgumentException("The student_id is mandatory");
        }
        if (request.getReason() == null || request.getReason().isBlank()) {
            throw new IllegalArgumentException("The reason is mandatory");
        }
        if (request.getReason().trim().length() > NoticeDispatch.REASON_MAX_LENGTH) {
            throw new IllegalArgumentException("The reason must contain at most 500 characters");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("The idempotency key is mandatory");
        }
        if (actorId == null || actorId.isBlank()) {
            throw new IllegalArgumentException("The actor is mandatory");
        }
    }

    private ManualNoticeResultDto toResult(NoticeDispatch notice, boolean replayed) {
        return ManualNoticeResultDto.builder()
                .noticeId(notice.getId())
                .createdAt(notice.getCreatedAt())
                .replayed(replayed)
                .build();
    }
}
