package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxStatus;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.configs.OutboxPublisherProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the Outbox publisher service (US-02 T1b / T3).
 */
@ExtendWith(MockitoExtension.class)
class OutboxPublisherServiceImplTest {

    private static final String TOPIC = "administration.events";
    private static final String DLT_TOPIC = "administration.events.DLT";
    private static final String PARAM_KEY = "xp_base_dificultad";
    private static final String OTHER_PARAM_KEY = "reintentos_max";
    private static final String PAYLOAD = "{\"eventId\":\"a9b1c2d3-e4f5-4678-90ab-cdef12345678\","
            + "\"eventType\":\"GLOBAL-CONFIGURATION-CHANGED\",\"eventVersion\":1,"
            + "\"timestamp\":\"2026-09-19T14:30:00Z\",\"producer\":\"tema-12-backoffice-service\","
            + "\"payload\":{\"paramKey\":\"xp_base_dificultad\",\"version\":2}}";
    private static final int BATCH_SIZE = 100;
    private static final long SEND_TIMEOUT_MS = 10000L;
    private static final int MAX_RETRIES = 5;
    private static final long BACKOFF_BASE_MS = 2000L;
    private static final long BACKOFF_MAX_MS = 120000L;

    @Mock
    private OutboxMessageRepository outboxMessageRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private OutboxPublisherServiceImpl outboxPublisherService;

    @BeforeEach
    void setUp() {
        OutboxPublisherProperties properties = new OutboxPublisherProperties();
        properties.setTopic(TOPIC);
        properties.setBatchSize(BATCH_SIZE);
        properties.setSendTimeoutMs(SEND_TIMEOUT_MS);
        properties.setMaxRetries(MAX_RETRIES);
        properties.setBackoffBaseMs(BACKOFF_BASE_MS);
        properties.setBackoffMaxMs(BACKOFF_MAX_MS);
        properties.setDltTopic(DLT_TOPIC);
        outboxPublisherService =
                new OutboxPublisherServiceImpl(outboxMessageRepository, kafkaTemplate, properties);
    }

    private OutboxMessage pendingMessage(String paramKey) {
        OutboxMessage message = new OutboxMessage();
        message.setId(UUID.randomUUID());
        message.setAggregateType("GlobalParameter");
        message.setAggregateId(paramKey);
        message.setParamKey(paramKey);
        message.setEventType("GLOBAL-CONFIGURATION-CHANGED");
        message.setPayload(PAYLOAD);
        message.setStatus(OutboxStatus.PENDING);
        message.setRetryCount(0);
        message.setCreatedAt(OffsetDateTime.now());
        return message;
    }

    private CompletableFuture<SendResult<String, String>> acknowledged() {
        return CompletableFuture.completedFuture(null);
    }

    private CompletableFuture<SendResult<String, String>> rejected() {
        return CompletableFuture.failedFuture(new IllegalStateException("broker unavailable"));
    }

    @Test
    @DisplayName("No pending rows: Kafka is never contacted")
    void publishPendingMessages_noPendingRows_doesNotCallKafkaTemplate() {
        // GIVEN
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        verifyNoInteractions(kafkaTemplate);
        verify(outboxMessageRepository, never()).save(any(OutboxMessage.class));
    }

    @Test
    @DisplayName("Pending rows are queried as PENDING with the configured batch size")
    void publishPendingMessages_always_queriesPendingRowsWithTheConfiguredBatchSize() {
        // GIVEN
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        verify(outboxMessageRepository)
                .findReadyToPublish(eq(OutboxStatus.PENDING), any(OffsetDateTime.class), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(BATCH_SIZE);
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
    }

    @Test
    @DisplayName("The parameter key is used as the Kafka partition key (CA4)")
    void publishPendingMessages_withPendingRow_publishesUsingParamKeyAsPartitionKey() {
        // GIVEN
        OutboxMessage message = pendingMessage(PARAM_KEY);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(message));
        when(kafkaTemplate.send(TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(acknowledged());

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        verify(kafkaTemplate).send(TOPIC, PARAM_KEY, PAYLOAD);
    }

    @Test
    @DisplayName("An acknowledged row is marked PUBLISHED and its instant is stored")
    void publishPendingMessages_brokerAcknowledges_marksRowAsPublishedAndStoresTheInstant() {
        // GIVEN
        OutboxMessage message = pendingMessage(PARAM_KEY);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(message));
        when(kafkaTemplate.send(TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(acknowledged());

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        ArgumentCaptor<OutboxMessage> savedCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxMessageRepository).save(savedCaptor.capture());
        assertThat(savedCaptor.getValue().getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(savedCaptor.getValue().getPublishedAt()).isNotNull();
    }

    @Test
    @DisplayName("A failing row within the retry budget is scheduled with exponential backoff")
    void publishPendingMessages_failureWithinBudget_schedulesBackoffRetry() {
        // GIVEN
        OutboxMessage failing = pendingMessage(PARAM_KEY);
        OutboxMessage succeeding = pendingMessage(OTHER_PARAM_KEY);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(failing, succeeding));
        when(kafkaTemplate.send(TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(rejected());
        when(kafkaTemplate.send(TOPIC, OTHER_PARAM_KEY, PAYLOAD)).thenReturn(acknowledged());
        OffsetDateTime before = OffsetDateTime.now();

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        assertThat(failing.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(failing.getRetryCount()).isEqualTo(1);
        assertThat(failing.getNextAttemptAt()).isAfter(before);
        verify(outboxMessageRepository, times(1)).save(failing);
        assertThat(succeeding.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        verify(outboxMessageRepository, times(1)).save(succeeding);
    }

    @Test
    @DisplayName("After the retry budget the row is forwarded to the DLT and marked DEAD_LETTER")
    void publishPendingMessages_exhaustsRetries_forwardsToDltAndMarksDeadLetter() {
        // GIVEN
        OutboxMessage message = pendingMessage(PARAM_KEY);
        message.setRetryCount(MAX_RETRIES - 1);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(message));
        when(kafkaTemplate.send(TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(rejected());
        when(kafkaTemplate.send(DLT_TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(acknowledged());

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        verify(kafkaTemplate).send(DLT_TOPIC, PARAM_KEY, PAYLOAD);
        ArgumentCaptor<OutboxMessage> savedCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxMessageRepository).save(savedCaptor.capture());
        assertThat(savedCaptor.getValue().getStatus()).isEqualTo(OutboxStatus.DEAD_LETTER);
        assertThat(savedCaptor.getValue().getPublishedAt()).isNotNull();
    }

    @Test
    @DisplayName("If the DLT is unavailable the row stays PENDING to be retried on the next cycle")
    void publishPendingMessages_dltUnavailable_keepsRowPending() {
        // GIVEN
        OutboxMessage message = pendingMessage(PARAM_KEY);
        message.setRetryCount(MAX_RETRIES - 1);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(message));
        when(kafkaTemplate.send(TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(rejected());
        when(kafkaTemplate.send(DLT_TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(rejected());

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(message.getNextAttemptAt()).isNotNull();
        verify(outboxMessageRepository, times(1)).save(message);
    }

    @Test
    @DisplayName("An interrupted send restores the interrupt flag and leaves the row PENDING")
    void publishPendingMessages_sendIsInterrupted_restoresTheInterruptFlagAndKeepsTheRowPending() {
        // GIVEN
        OutboxMessage message = pendingMessage(PARAM_KEY);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(message));
        when(kafkaTemplate.send(TOPIC, PARAM_KEY, PAYLOAD)).thenReturn(new CompletableFuture<>());
        Thread.currentThread().interrupt();

        // WHEN
        outboxPublisherService.publishPendingMessages();

        // THEN
        assertThat(Thread.interrupted()).isTrue();
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PENDING);
        verify(outboxMessageRepository, never()).save(any(OutboxMessage.class));
    }

    @Test
    @DisplayName("A Kafka failure never escapes towards the scheduler")
    void publishPendingMessages_kafkaFails_doesNotPropagateTheExceptionToTheScheduler() {
        // GIVEN
        OutboxMessage message = pendingMessage(PARAM_KEY);
        when(outboxMessageRepository.findReadyToPublish(
                        eq(OutboxStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(message));
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(rejected());

        // WHEN + THEN
        assertThatCode(() -> outboxPublisherService.publishPendingMessages()).doesNotThrowAnyException();
    }
}