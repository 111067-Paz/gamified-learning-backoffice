package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.reporting.exceptions.DeadLetterPublishException;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * What the listeners do when they throw: retry, then the Dead Letter Topic of
 * the source topic, and never a silent skip.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("KafkaConsumerConfig: failure handling of the listeners")
class KafkaConsumerConfigTest {

    private static final String TOPIC = "courses.events";

    @Mock
    private DeadLetterPublisher deadLetterPublisher;

    @Mock
    private Consumer<?, ?> consumer;

    @Mock
    private MessageListenerContainer container;

    @Test
    @DisplayName("deadLetterRecoverer: sends the raw record to the DLT of its topic with the reason")
    void deadLetterRecoverer_failedRecord_publishesItToItsTopicDlt() {
        // GIVEN
        ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, 7L, "key-1", "{\"event_id\":\"e-1\"}");
        ConsumerRecordRecoverer recoverer = KafkaConsumerConfig.deadLetterRecoverer(deadLetterPublisher);

        // WHEN
        recoverer.accept(record, new IllegalStateException("database is down"));

        // THEN
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(deadLetterPublisher).publish(
                eq(TOPIC),
                eq("key-1"),
                eq("{\"event_id\":\"e-1\"}"),
                reason.capture());
        assertThat(reason.getValue()).isEqualTo("listener-failed: IllegalStateException database is down");
    }

    @Test
    @DisplayName("deadLetterRecoverer: names the cause of a wrapped listener error, not the wrapper")
    void deadLetterRecoverer_wrappedFailure_reasonNamesTheCause() {
        // GIVEN
        ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, 1L, null, "{}");
        Exception wrapped = new RuntimeException("Listener failed", new IllegalArgumentException("bad row"));

        // WHEN
        KafkaConsumerConfig.deadLetterRecoverer(deadLetterPublisher).accept(record, wrapped);

        // THEN: a record without key still travels, with a null key
        verify(deadLetterPublisher).publish(
                eq(TOPIC), isNull(),
                eq("{}"),
                eq("listener-failed: IllegalArgumentException bad row"));
    }

    @Test
    @DisplayName("deadLetterRecoverer: cuts a long message and keeps the header on one line")
    void deadLetterRecoverer_longMultilineMessage_reasonIsShortAndSingleLine() {
        // GIVEN
        ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, 1L, "k", "{}");
        Exception failure = new IllegalStateException("line one\nline two\r\n" + "x".repeat(500));

        // WHEN
        KafkaConsumerConfig.deadLetterRecoverer(deadLetterPublisher).accept(record, failure);

        // THEN
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(deadLetterPublisher).publish(anyString(), anyString(), anyString(), reason.capture());
        assertThat(reason.getValue()).hasSize(KafkaConsumerConfig.REASON_MAX_LENGTH)
                .doesNotContain("\n", "\r");
    }

    @Test
    @DisplayName("deadLetterRecoverer: a record with no value (tombstone) is sent with a null value")
    void deadLetterRecoverer_recordWithoutValue_publishesNullValue() {
        // GIVEN
        ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, 1L, "k", null);

        // WHEN
        KafkaConsumerConfig.deadLetterRecoverer(deadLetterPublisher)
                .accept(record, new IllegalStateException("boom"));

        // THEN
        verify(deadLetterPublisher).publish(anyString(), anyString(), isNull(), anyString());
    }

    @Test
    @DisplayName("deadLetterRecoverer: when the DLT send fails, the error reaches the container so the record is retried")
    void deadLetterRecoverer_dltSendFails_propagatesTheFailure() {
        // GIVEN
        ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, 1L, "k", "{}");
        doThrow(new DeadLetterPublishException(TOPIC + ".DLT", new IllegalStateException("broker down")))
                .when(deadLetterPublisher).publish(anyString(), anyString(), anyString(), anyString());

        // WHEN / THEN
        assertThatThrownBy(() -> KafkaConsumerConfig.deadLetterRecoverer(deadLetterPublisher)
                .accept(record, new IllegalStateException("boom")))
                .isInstanceOf(DeadLetterPublishException.class);
    }

    @Test
    @DisplayName("kafkaListenerErrorHandler: retries the record the configured times before the DLT")
    void kafkaListenerErrorHandler_failingRecord_isRetriedThenDeadLettered() {
        // GIVEN: two retries with a 1 ms wait, so the test does not sleep
        DefaultErrorHandler handler = new KafkaConsumerConfig()
                .kafkaListenerErrorHandler(deadLetterPublisher, new MockEnvironment()
                        .withProperty("ingestion.listener.retry.max-retries", "2")
                        .withProperty("ingestion.listener.retry.initial-interval-ms", "1")
                        .withProperty("ingestion.listener.retry.multiplier", "1.0")
                        .withProperty("ingestion.listener.retry.max-interval-ms", "1"));
        ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, 3L, "k", "{}");
        Exception failure = new IllegalStateException("database is down");

        // WHEN: the first failure and the first retry ask the container to redeliver the record
        assertThatThrownBy(() -> handler.handleRemaining(failure, List.of(record), consumer, container))
                .hasMessageContaining("Record in retry");
        assertThatThrownBy(() -> handler.handleRemaining(failure, List.of(record), consumer, container))
                .hasMessageContaining("Record in retry");
        verify(deadLetterPublisher, never()).publish(anyString(), anyString(), anyString(), anyString());

        // THEN: the third failure ends the retries and the record is on the DLT exactly once
        handler.handleRemaining(failure, List.of(record), consumer, container);
        verify(deadLetterPublisher).publish(
                eq(TOPIC), eq("k"),
                eq("{}"), any());
    }
}
