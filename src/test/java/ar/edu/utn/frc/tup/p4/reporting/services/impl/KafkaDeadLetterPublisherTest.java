package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class KafkaDeadLetterPublisherTest {

    @Mock
    private KafkaTemplate<String, String> stringKafkaTemplate;

    @Captor
    private ArgumentCaptor<ProducerRecord<String, String>> recordCaptor;

    private KafkaDeadLetterPublisher deadLetterPublisher;

    @BeforeEach
    void setUp() {
        deadLetterPublisher = new KafkaDeadLetterPublisher(stringKafkaTemplate);
    }

    @Test
    @DisplayName("A malformed record is sent to <sourceTopic>.DLT keeping the original key and value")
    void publish_malformedRecord_sendsToDltTopicWithOriginalKeyAndValue() {
        // WHEN
        deadLetterPublisher.publish("challenges.results", "alu-9843", "{ not a json }", "envelope malformado");

        // THEN
        verify(stringKafkaTemplate).send(recordCaptor.capture());
        ProducerRecord<String, String> sent = recordCaptor.getValue();
        assertThat(sent.topic()).isEqualTo("challenges.results.DLT");
        assertThat(sent.key()).isEqualTo("alu-9843");
        assertThat(sent.value()).isEqualTo("{ not a json }");
    }

    @Test
    @DisplayName("The DLT record carries the original topic and the rejection reason as headers")
    void publish_malformedRecord_addsOriginalTopicAndReasonHeaders() {
        // WHEN
        deadLetterPublisher.publish("courses.lifecycle", "cur-1", "{}", "envelope sin eventId/eventType");

        // THEN
        verify(stringKafkaTemplate).send(recordCaptor.capture());
        ProducerRecord<String, String> sent = recordCaptor.getValue();

        Header originalTopicHeader = sent.headers().lastHeader("x-dlt-original-topic");
        Header reasonHeader = sent.headers().lastHeader("x-dlt-reason");

        assertThat(originalTopicHeader).isNotNull();
        assertThat(new String(originalTopicHeader.value(), StandardCharsets.UTF_8)).isEqualTo("courses.lifecycle");
        assertThat(reasonHeader).isNotNull();
        assertThat(new String(reasonHeader.value(), StandardCharsets.UTF_8))
                .isEqualTo("envelope sin eventId/eventType");
    }

    @Test
    @DisplayName("A null key is preserved, not replaced with a placeholder")
    void publish_nullKey_isPreserved() {
        // WHEN
        deadLetterPublisher.publish("challenges.results", null, "{ not a json }", "envelope malformado");

        // THEN
        verify(stringKafkaTemplate).send(recordCaptor.capture());
        assertThat(recordCaptor.getValue().key()).isNull();
    }
}
