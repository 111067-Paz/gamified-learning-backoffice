package ar.edu.utn.frc.tup.p4.administration.consumers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ar.edu.utn.frc.tup.p4.administration.dtos.catalog.ParameterCatalogEventDto;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterCatalogService;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("ParameterCatalogConsumer")
class ParameterCatalogConsumerTest {
    private static final String TOPIC = "parameters.catalog.events";
    @Mock
    private ParameterCatalogService parameterCatalogService;
    @Mock
    private ProcessedEventRegistry processedEventRegistry;
    @Mock
    private DeadLetterPublisher deadLetterPublisher;

    @Test
    @DisplayName("accepts camelCase envelope and delegates the declaration")
    void onCatalogEvent_camelCaseEnvelope_processesEvent() {
        // GIVEN
        ParameterCatalogConsumer consumer = consumer();
        String value = "{\"eventId\":\"evt-1\",\"eventType\":\"PARAMETER_CATALOG_DECLARED\","
                + "\"producer\":\"tema-10-roadmap-service\",\"payload\":{\"ownerMicroservice\":\"T10_ROADMAP\","
                + "\"catalogVersion\":1,\"parameters\":[]}}";
        when(processedEventRegistry.shouldProcess("evt-1", "PARAMETER_CATALOG_DECLARED", TOPIC,
                ParameterCatalogConsumer.CONSUMER_NAME)).thenReturn(true);

        // WHEN
        consumer.onCatalogEvent(record(value));

        // THEN
        verify(parameterCatalogService).receive(any(ParameterCatalogEventDto.class), eq("T10_ROADMAP"));
        verify(deadLetterPublisher, never()).publish(any(), any(), any(), any());
    }

    @Test
    @DisplayName("dead-letters malformed JSON with the contract reason")
    void onCatalogEvent_malformedJson_publishesToDeadLetterTopic() {
        // GIVEN
        ParameterCatalogConsumer consumer = consumer();

        // WHEN
        consumer.onCatalogEvent(record("not-json"));

        // THEN
        verify(deadLetterPublisher).publish(TOPIC, "T10_ROADMAP", "not-json", "malformed envelope");
        verify(parameterCatalogService, never()).receive(any(), any());
    }

    @Test
    @DisplayName("ignores events with a different event type")
    void onCatalogEvent_otherEventType_ignoresRecord() {
        // GIVEN
        ParameterCatalogConsumer consumer = consumer();
        String value = "{\"event_id\":\"evt-1\",\"event_type\":\"OTHER\"}";

        // WHEN
        consumer.onCatalogEvent(record(value));

        // THEN
        verify(processedEventRegistry, never()).shouldProcess(any(), any(), any(), any());
        verify(parameterCatalogService, never()).receive(any(), any());
        verify(deadLetterPublisher, never()).publish(any(), any(), any(), any());
    }

    @Test
    @DisplayName("discards duplicate event ids before applying the catalog")
    void onCatalogEvent_duplicateEvent_discardsIt() {
        // GIVEN
        ParameterCatalogConsumer consumer = consumer();
        String value = snakeCaseEvent();
        when(processedEventRegistry.shouldProcess("evt-1", "PARAMETER_CATALOG_DECLARED", TOPIC,
                ParameterCatalogConsumer.CONSUMER_NAME)).thenReturn(false);

        // WHEN
        consumer.onCatalogEvent(record(value));

        // THEN
        verify(parameterCatalogService, never()).receive(any(), any());
        verify(deadLetterPublisher, never()).publish(any(), any(), any(), any());
    }

    @Test
    @DisplayName("dead-letters a catalog larger than 256 KB")
    void onCatalogEvent_oversizedMessage_publishesToDeadLetterTopic() {
        // GIVEN
        ParameterCatalogConsumer consumer = consumer();
        String value = "x".repeat(256 * 1024 + 1);

        // WHEN
        consumer.onCatalogEvent(record(value));

        // THEN
        verify(deadLetterPublisher).publish(TOPIC, "T10_ROADMAP", value, "message exceeds 256 KB");
        verify(parameterCatalogService, never()).receive(any(), any());
    }

    private ParameterCatalogConsumer consumer() {
        return new ParameterCatalogConsumer(new ObjectMapper(), parameterCatalogService,
                processedEventRegistry, deadLetterPublisher);
    }

    private ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>(TOPIC, 0, 0L, "T10_ROADMAP", value);
    }

    private String snakeCaseEvent() {
        return "{\"event_id\":\"evt-1\",\"event_type\":\"PARAMETER_CATALOG_DECLARED\","
                + "\"producer\":\"tema-10-roadmap-service\",\"payload\":{\"owner_microservice\":\"T10_ROADMAP\","
                + "\"catalog_version\":1,\"parameters\":[]}}";
    }
}
