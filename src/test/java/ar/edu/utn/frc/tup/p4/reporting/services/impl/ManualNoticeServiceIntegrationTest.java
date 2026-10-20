package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeResultDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.NoticeDispatch;
import ar.edu.utn.frc.tup.p4.reporting.repositories.NoticeDispatchRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualNoticeService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cross-testing of teammate's S3-31 (HU24) against a real PostgreSQL: the
 * idempotency of the manual notice rests on the native INSERT ... ON
 * CONFLICT of V38, which the unit tests mock, and on the outbox row being
 * written in the same transaction as the notice.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.flyway.enabled=true",
        "spring.flyway.schemas=administration,reporting",
        "spring.flyway.default-schema=administration"
})
@DisplayName("S3-31 manual notice on PostgreSQL (cross-testing teammate)")
class ManualNoticeServiceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("backoffice_db")
            .withUsername("backoffice")
            .withPassword("backoffice");

    private static final String EVENT_TYPE = "MANUAL_STUDENT_NOTICE_REQUESTED";

    private static final String COHORT = "6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b";

    private static final String TEACHER = "prof-it";

    private static final int CALLERS = 2;

    private static final long WAIT_SECONDS = 30L;

    private final ManualNoticeService manualNoticeService;

    private final NoticeDispatchRepository noticeDispatchRepository;

    private final OutboxMessageRepository outboxMessageRepository;

    private final ObjectMapper objectMapper;

    @Autowired
    ManualNoticeServiceIntegrationTest(ManualNoticeService manualNoticeService,
                                       NoticeDispatchRepository noticeDispatchRepository,
                                       OutboxMessageRepository outboxMessageRepository,
                                       ObjectMapper objectMapper) {
        this.manualNoticeService = manualNoticeService;
        this.noticeDispatchRepository = noticeDispatchRepository;
        this.outboxMessageRepository = outboxMessageRepository;
        this.objectMapper = objectMapper;
    }

    private static ManualNoticeRequestDto request(UUID studentId) {
        return ManualNoticeRequestDto.builder()
                .courseId(COHORT)
                .studentId(studentId)
                .reason("Te recordamos que tenés evaluaciones pendientes.")
                .build();
    }

    private List<OutboxMessage> noticeEventsOf(UUID noticeId) {
        return outboxMessageRepository.findAll().stream()
                .filter(message -> EVENT_TYPE.equals(message.getEventType()))
                .filter(message -> noticeId.toString().equals(message.getAggregateId()))
                .toList();
    }

    @Test
    @DisplayName("A new key stores one notice and writes its T11 event to the outbox, in snake_case")
    void notify_newKey_storesNoticeAndWritesItsEvent() throws JsonProcessingException {
        // GIVEN
        UUID studentId = UUID.randomUUID();
        String key = "it-new-" + UUID.randomUUID();

        // WHEN
        ManualNoticeResultDto result = manualNoticeService.notify(request(studentId), key, TEACHER);

        // THEN
        NoticeDispatch stored = noticeDispatchRepository.findByIdempotencyKey(key).orElseThrow();
        assertThat(result.isReplayed()).isFalse();
        assertThat(stored.getId()).isEqualTo(result.getNoticeId());
        assertThat(stored.getRequestedBy()).isEqualTo(TEACHER);
        List<OutboxMessage> events = noticeEventsOf(result.getNoticeId());
        assertThat(events).hasSize(1);
        OutboxMessage event = events.get(0);
        assertThat(event.getTopic()).isEqualTo("notifications.events");
        // Key of the T11 contract (C3-05): the student, so its notices keep their order.
        assertThat(event.getParamKey()).isEqualTo(studentId.toString());
        JsonNode payload = objectMapper.readTree(event.getPayload()).get("payload");
        assertThat(payload.get("notice_id").asText()).isEqualTo(result.getNoticeId().toString());
        assertThat(payload.get("student_id").asText()).isEqualTo(studentId.toString());
        assertThat(payload.get("course_cohort_id").asText()).isEqualTo(COHORT);
        assertThat(payload.get("sent_by").asText()).isEqualTo(TEACHER);
        assertThat(payload.has("sentBy")).isFalse();
    }

    @Test
    @DisplayName("A retry with the same key answers the same notice and writes no second event")
    void notify_sameKeyTwice_replaysWithoutSecondEvent() {
        // GIVEN
        UUID studentId = UUID.randomUUID();
        String key = "it-retry-" + UUID.randomUUID();
        ManualNoticeResultDto first = manualNoticeService.notify(request(studentId), key, TEACHER);

        // WHEN
        ManualNoticeResultDto retry = manualNoticeService.notify(request(studentId), "  " + key + "  ", TEACHER);

        // THEN
        assertThat(retry.isReplayed()).isTrue();
        assertThat(retry.getNoticeId()).isEqualTo(first.getNoticeId());
        assertThat(noticeEventsOf(first.getNoticeId())).hasSize(1);
    }

    @Test
    @DisplayName("Two simultaneous requests with the same key store one notice and one event (CA3)")
    void notify_sameKeyAtOnce_storesOneNoticeAndOneEvent() throws Exception {
        // GIVEN: both callers wait at the same gate and then call at once
        UUID studentId = UUID.randomUUID();
        String key = "it-race-" + UUID.randomUUID();
        CountDownLatch gate = new CountDownLatch(1);
        Callable<ManualNoticeResultDto> call = () -> {
            gate.await(WAIT_SECONDS, TimeUnit.SECONDS);
            return manualNoticeService.notify(request(studentId), key, TEACHER);
        };
        ExecutorService pool = Executors.newFixedThreadPool(CALLERS);
        List<ManualNoticeResultDto> results;
        try {
            List<Future<ManualNoticeResultDto>> futures = List.of(pool.submit(call), pool.submit(call));
            gate.countDown();

            // WHEN
            results = List.of(
                    futures.get(0).get(WAIT_SECONDS, TimeUnit.SECONDS),
                    futures.get(1).get(WAIT_SECONDS, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }

        // THEN
        assertThat(results).extracting(ManualNoticeResultDto::getNoticeId).containsOnly(results.get(0).getNoticeId());
        assertThat(results).extracting(ManualNoticeResultDto::isReplayed).containsExactlyInAnyOrder(false, true);
        assertThat(noticeDispatchRepository.findAll())
                .filteredOn(notice -> key.equals(notice.getIdempotencyKey()))
                .hasSize(1);
        assertThat(noticeEventsOf(results.get(0).getNoticeId())).hasSize(1);
    }

    @Test
    @DisplayName("A reason over 450 characters is rejected before anything is stored")
    void notify_reasonTooLong_storesNothing() {
        // GIVEN
        String key = "it-long-" + UUID.randomUUID();
        ManualNoticeRequestDto tooLong = request(UUID.randomUUID());
        tooLong.setReason("x".repeat(NoticeDispatch.REASON_MAX_LENGTH + 1));

        // WHEN / THEN
        assertThatThrownBy(() -> manualNoticeService.notify(tooLong, key, TEACHER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(noticeDispatchRepository.findByIdempotencyKey(key)).isEmpty();
    }
}
