package ar.edu.utn.frc.tup.p4.administration.consumers;

import ar.edu.utn.frc.tup.p4.administration.services.ProcessedEventRegistry;
import ar.edu.utn.frc.tup.p4.configs.OutboxPublisherProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReferenceConfigConsumerTest {

    private static final String TOPIC = "administration.events";
    private static final String DLT_TOPIC = "administration.events.DLT";
    private static final String VALID_ENVELOPE = "{"
            + "\"eventId\":\"evt-1\",\"eventType\":\"GLOBAL-CONFIGURATION-CHANGED\","
            + "\"eventVersion\":1,"
            + "\"timestamp\":\"2026-09-19T14:30:00Z\",\"producer\":\"tema-12-backoffice-service\","
            + "\"payload\":{\"paramKey\":\"xp_base_dificultad\",\"version\":2}}";
    private static final String MALFORMED_ENVELOPE = "{ not a json }";

    @Mock
    private ProcessedEventRegistry processedEventRegistry;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private ReferenceConfigConsumer referenceConfigConsumer;

    @BeforeEach
    void setUp() {
        OutboxPublisherProperties properties = new OutboxPublisherProperties();
        properties.setTopic(TOPIC);
        properties.setDltTopic(DLT_TOPIC);
        referenceConfigConsumer =
                new ReferenceConfigConsumer(processedEventRegistry, new ObjectMapper(), properties, kafkaTemplate);
    }

    private ConsumerRecord<String, String> record(String key, String value) {
        return new ConsumerRecord<>(TOPIC, 0, 0L, key, value);
    }

    @Test
    @DisplayName("A valid envelope is evaluated by the idempotency registry")
    void onConfigurationChanged_validEnvelope_evaluatesIdempotency() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(eq("evt-1"), eq("xp_base_dificultad"), eq(2)))
                .thenReturn(true);

        // WHEN
        referenceConfigConsumer.onConfigurationChanged(record("xp_base_dificultad", VALID_ENVELOPE));

        // THEN
        verify(processedEventRegistry).shouldProcess("evt-1", "xp_base_dificultad", 2);
    }

    @Test
    @DisplayName("Without a Kafka key, the parameter is identified by payload.paramKey")
    void onConfigurationChanged_nullKafkaKey_usesPayloadParamKey() {
        // GIVEN
        when(processedEventRegistry.shouldProcess(eq("evt-1"), eq("xp_base_dificultad"), eq(2)))
                .thenReturn(true);

        // WHEN
        referenceConfigConsumer.onConfigurationChanged(record(null, VALID_ENVELOPE));

        // THEN
        verify(processedEventRegistry).shouldProcess("evt-1", "xp_base_dificultad", 2);
    }

    @Test
    @DisplayName("A malformed envelope is forwarded to the DLT and never reaches the registry")
    void onConfigurationChanged_malformedEnvelope_forwardsToDltAndNeverReachesTheRegistry() {
        // GIVEN
        // WHEN
        assertThatCode(() ->
                referenceConfigConsumer.onConfigurationChanged(record(null, MALFORMED_ENVELOPE)))
                .doesNotThrowAnyException();

        // THEN
        verifyNoInteractions(processedEventRegistry);
        verify(kafkaTemplate).send(DLT_TOPIC, null, MALFORMED_ENVELOPE);
    }
}