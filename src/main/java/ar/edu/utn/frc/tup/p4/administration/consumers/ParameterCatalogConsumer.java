package ar.edu.utn.frc.tup.p4.administration.consumers;

import ar.edu.utn.frc.tup.p4.administration.dtos.catalog.ParameterCatalogEventDto;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterCatalogService;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Consumes and validates parameter catalog declaration events. */
@Component
@ConditionalOnProperty(name = "parameters.catalog.consumer.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
@SuppressWarnings("checkstyle:MagicNumber")
public class ParameterCatalogConsumer {
    /** Reason used when the incoming event cannot be deserialized. */
    private static final String MALFORMED_ENVELOPE = "malformed envelope";
    /** Stores or describes EVENT_TYPE. */
    static final String EVENT_TYPE = "PARAMETER_CATALOG_DECLARED";
    /** Stores or describes CONSUMER_NAME. */
    static final String CONSUMER_NAME = "parameter-catalog-consumer";
    /** Stores or describes MAX_MESSAGE_BYTES. */
    private static final int MAX_MESSAGE_BYTES = 256 * 1024;
    /** Maximum number of parameter entries accepted in one catalog event. */
    private static final int MAX_CATALOG_ENTRIES = 100;
    /** Stores or describes objectMapper. */
    private final ObjectMapper objectMapper;
    /** Stores or describes parameterCatalogService. */
    private final ParameterCatalogService parameterCatalogService;
    /** Stores or describes processedEventRegistry. */
    private final ProcessedEventRegistry processedEventRegistry;
    /** Stores or describes deadLetterPublisher. */
    private final DeadLetterPublisher deadLetterPublisher;

    /** Processes a catalog declaration record and routes invalid data to the DLT.
     *
     * @param record Kafka record containing the catalog event
     */
    @KafkaListener(topics = "${parameters.catalog.topic:parameters.catalog.events}",
            groupId = "${parameters.catalog.consumer.group-id:tema-12-backoffice-catalog-group}",
            properties = "auto.offset.reset=earliest")
    @Transactional
    public void onCatalogEvent(ConsumerRecord<String, String> record) {
        if (record.value() == null) {
            deadLetterPublisher.publish(record.topic(), record.key(), null, MALFORMED_ENVELOPE);
            return;
        }
        if (record.value().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_MESSAGE_BYTES) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), "message exceeds 256 KB");
            return;
        }
        ParameterCatalogEventDto event;
        try {
            event = objectMapper.readValue(record.value(), ParameterCatalogEventDto.class);
        } catch (JsonProcessingException exception) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), MALFORMED_ENVELOPE);
            return;
        }
        if (event.getEventId() == null || event.getEventType() == null) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), MALFORMED_ENVELOPE);
            return;
        }
        if (!EVENT_TYPE.equals(event.getEventType())) {
            log.debug("Ignored non-catalog eventType={} eventId={}", event.getEventType(), event.getEventId());
            return;
        }
        if (event.getPayload() == null || event.getPayload().getOwnerMicroservice() == null
                || event.getPayload().getCatalogVersion() == null || event.getPayload().getParameters() == null) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), MALFORMED_ENVELOPE);
            return;
        }
        if (event.getPayload().getParameters().size() > MAX_CATALOG_ENTRIES) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), "too many entries");
            return;
        }
        if (!processedEventRegistry.shouldProcess(event.getEventId(), event.getEventType(), record.topic(), CONSUMER_NAME)) {
            return;
        }
        try {
            parameterCatalogService.receive(event, record.key());
        } catch (IllegalArgumentException exception) {
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(), exception.getMessage());
        }
    }
}
