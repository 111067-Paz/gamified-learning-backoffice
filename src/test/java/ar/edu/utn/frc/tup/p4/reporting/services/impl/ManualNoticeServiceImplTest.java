package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.reporting.dtos.events.ManualStudentNoticeRequestedPayloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeResultDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.NoticeDispatch;
import ar.edu.utn.frc.tup.p4.reporting.repositories.NoticeDispatchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ManualNoticeServiceImpl}.
 */
@Tag("unit")
@DisplayName("ManualNoticeServiceImpl unit tests")
class ManualNoticeServiceImplTest {

    private static final String COURSE_ID = "COH-2026-2W2";
    private static final UUID STUDENT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String REASON = "Refuerzo pedagogico de practica";
    private static final String IDEMPOTENCY_KEY = "client-key-123";
    private static final String ACTOR_ID = "teacher-user-456";

    private Map<String, NoticeDispatch> storedByKey;
    private List<NoticeDispatch> savedNotices;
    private List<OutboxEventRequestDto> appendedEvents;
    private ManualNoticeServiceImpl manualNoticeService;

    @BeforeEach
    void setUp() {
        storedByKey = new HashMap<>();
        savedNotices = new ArrayList<>();
        appendedEvents = new ArrayList<>();

        NoticeDispatchRepository repository = (NoticeDispatchRepository) Proxy.newProxyInstance(
                NoticeDispatchRepository.class.getClassLoader(),
                new Class<?>[]{NoticeDispatchRepository.class},
                (proxy, method, args) -> {
                    if ("findByIdempotencyKey".equals(method.getName())) {
                        String key = (String) args[0];
                        return Optional.ofNullable(storedByKey.get(key));
                    }
                    if ("save".equals(method.getName())) {
                        NoticeDispatch entity = (NoticeDispatch) args[0];
                        savedNotices.add(entity);
                        storedByKey.put(entity.getIdempotencyKey(), entity);
                        return entity;
                    }
                    return null;
                }
        );

        DomainEventOutbox outbox = appendedEvents::add;
        manualNoticeService = new ManualNoticeServiceImpl(repository, outbox);
    }

    @Test
    @DisplayName("notify with a new idempotency key stores notice and appends outbox event")
    void notify_whenKeyIsNew_persistsNoticeAndAppendsEvent() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();

        // WHEN
        ManualNoticeResultDto result = manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID);

        // THEN
        assertNotNull(result);
        assertNotNull(result.getNoticeId());
        assertNotNull(result.getCreatedAt());
        assertFalse(result.isReplayed());

        assertEquals(1, savedNotices.size());
        NoticeDispatch saved = savedNotices.getFirst();
        assertEquals(IDEMPOTENCY_KEY, saved.getIdempotencyKey());
        assertEquals(COURSE_ID, saved.getCourseId());
        assertEquals(STUDENT_ID, saved.getStudentId());
        assertEquals(REASON, saved.getReason());
        assertEquals(ACTOR_ID, saved.getRequestedBy());
        assertNotNull(saved.getCreatedAt());

        assertEquals(1, appendedEvents.size());
        OutboxEventRequestDto outboxEvent = appendedEvents.getFirst();
        assertEquals("NoticeDispatch", outboxEvent.getAggregateType());
        assertEquals(STUDENT_ID.toString(), outboxEvent.getAggregateId());
        assertEquals(STUDENT_ID.toString(), outboxEvent.getPartitionKey());
        assertEquals("MANUAL_STUDENT_NOTICE_REQUESTED", outboxEvent.getEventType());
        assertEquals("notifications.events", outboxEvent.getTopic());
        assertTrue(outboxEvent.getPayload() instanceof ManualStudentNoticeRequestedPayloadDto);

        ManualStudentNoticeRequestedPayloadDto payload =
                (ManualStudentNoticeRequestedPayloadDto) outboxEvent.getPayload();
        assertEquals(COURSE_ID, payload.getCourseId());
        assertEquals(STUDENT_ID, payload.getStudentId());
        assertEquals(REASON, payload.getReason());
        assertEquals(ACTOR_ID, payload.getRequestedBy());
        assertEquals("backoffice-service", payload.getSource());
    }

    @Test
    @DisplayName("notify with an existing idempotency key returns stored result with replayed true and no side effects")
    void notify_whenKeyExists_returnsStoredAndDoesNotAppendEvent() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();
        UUID existingId = UUID.randomUUID();
        OffsetDateTime existingCreatedAt = OffsetDateTime.now(ZoneOffset.UTC).minusHours(1);
        NoticeDispatch stored = new NoticeDispatch();
        stored.setId(existingId);
        stored.setIdempotencyKey(IDEMPOTENCY_KEY);
        stored.setCourseId(COURSE_ID);
        stored.setStudentId(STUDENT_ID);
        stored.setReason(REASON);
        stored.setRequestedBy(ACTOR_ID);
        stored.setCreatedAt(existingCreatedAt);
        storedByKey.put(IDEMPOTENCY_KEY, stored);

        // WHEN
        ManualNoticeResultDto result = manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID);

        // THEN
        assertNotNull(result);
        assertEquals(existingId, result.getNoticeId());
        assertEquals(existingCreatedAt, result.getCreatedAt());
        assertTrue(result.isReplayed());
        assertEquals(0, savedNotices.size());
        assertEquals(0, appendedEvents.size());
    }

    @Test
    @DisplayName("notify with null request throws IllegalArgumentException")
    void notify_whenRequestIsNull_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = null;

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID));

        // THEN
        assertEquals("The notice request must not be null", exception.getMessage());
    }

    @Test
    @DisplayName("notify with null courseId throws IllegalArgumentException")
    void notify_whenCourseIdIsNull_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(null)
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID));

        // THEN
        assertEquals("The course_id is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with blank courseId throws IllegalArgumentException")
    void notify_whenCourseIdIsBlank_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId("   ")
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID));

        // THEN
        assertEquals("The course_id is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with null studentId throws IllegalArgumentException")
    void notify_whenStudentIdIsNull_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(null)
                .reason(REASON)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID));

        // THEN
        assertEquals("The student_id is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with null reason throws IllegalArgumentException")
    void notify_whenReasonIsNull_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(null)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID));

        // THEN
        assertEquals("The reason is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with blank reason throws IllegalArgumentException")
    void notify_whenReasonIsBlank_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason("   \t\n  ")
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID));

        // THEN
        assertEquals("The reason is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with reason exceeding 500 characters throws IllegalArgumentException")
    void notify_whenReasonExceeds500Chars_throwsIllegalArgumentException() {
        // GIVEN
        String oversizedReason = "a".repeat(501);
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(oversizedReason)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID));

        // THEN
        assertEquals("The reason must contain at most 500 characters", exception.getMessage());
    }

    @Test
    @DisplayName("notify with reason exactly 500 characters persists notice successfully")
    void notify_whenReasonIs500CharsExact_persistsNotice() {
        // GIVEN
        String exactReason = "r".repeat(500);
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(exactReason)
                .build();

        // WHEN
        ManualNoticeResultDto result = manualNoticeService.notify(request, IDEMPOTENCY_KEY, ACTOR_ID);

        // THEN
        assertNotNull(result);
        assertFalse(result.isReplayed());
        assertEquals(1, savedNotices.size());
        assertEquals(500, savedNotices.getFirst().getReason().length());
    }

    @Test
    @DisplayName("notify with null idempotency key throws IllegalArgumentException")
    void notify_whenIdempotencyKeyIsNull_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, null, ACTOR_ID));

        // THEN
        assertEquals("The idempotency key is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with blank idempotency key throws IllegalArgumentException")
    void notify_whenIdempotencyKeyIsBlank_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, "   ", ACTOR_ID));

        // THEN
        assertEquals("The idempotency key is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with null actorId throws IllegalArgumentException")
    void notify_whenActorIdIsNull_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, null));

        // THEN
        assertEquals("The actor is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify with blank actorId throws IllegalArgumentException")
    void notify_whenActorIdIsBlank_throwsIllegalArgumentException() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .reason(REASON)
                .build();

        // WHEN
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> manualNoticeService.notify(request, IDEMPOTENCY_KEY, "   "));

        // THEN
        assertEquals("The actor is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("notify trims courseId, reason, idempotencyKey and actorId before saving")
    void notify_whenInputsHaveSurroundingSpaces_trimsValues() {
        // GIVEN
        ManualNoticeRequestDto request = ManualNoticeRequestDto.builder()
                .courseId("  " + COURSE_ID + "  ")
                .studentId(STUDENT_ID)
                .reason("  " + REASON + "  ")
                .build();
        String untrimmedKey = "  " + IDEMPOTENCY_KEY + "  ";
        String untrimmedActor = "  " + ACTOR_ID + "  ";

        // WHEN
        ManualNoticeResultDto result = manualNoticeService.notify(request, untrimmedKey, untrimmedActor);

        // THEN
        assertNotNull(result);
        assertEquals(1, savedNotices.size());
        NoticeDispatch saved = savedNotices.getFirst();
        assertEquals(COURSE_ID, saved.getCourseId());
        assertEquals(REASON, saved.getReason());
        assertEquals(IDEMPOTENCY_KEY, saved.getIdempotencyKey());
        assertEquals(ACTOR_ID, saved.getRequestedBy());
    }
}
