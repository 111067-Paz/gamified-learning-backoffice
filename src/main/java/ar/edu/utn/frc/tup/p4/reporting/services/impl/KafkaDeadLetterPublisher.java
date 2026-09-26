package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Kafka-backed {@link DeadLetterPublisher} (US-08 T4).
 *
 * <p>Reuses the single {@code KafkaTemplate<String, String>} already wired
 * for the Outbox publisher ({@code KafkaProducerConfig}): the DLT record
 * carries the same raw, already-serialized value the source consumer could
 * not parse, so no extra (de)serialization is needed.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KafkaDeadLetterPublisher implements DeadLetterPublisher {

    /** Suffix appended to the source topic to get its Dead Letter Topic. */
    private static final String DLT_SUFFIX = ".DLT";

    /** Header carrying the topic the malformed record was consumed from. */
    private static final String HEADER_ORIGINAL_TOPIC = "x-dlt-original-topic";

    /** Header carrying the human-readable rejection reason. */
    private static final String HEADER_REASON = "x-dlt-reason";

    /** Template shared with the Outbox publisher. */
    private final KafkaTemplate<String, String> stringKafkaTemplate;

    /**
     * Sends the raw record to the source topic's DLT with the rejection headers.
     *
     * @param sourceTopic topic the malformed record was consumed from
     * @param key Kafka key of the original record, may be null
     * @param value raw Kafka value of the original record
     * @param reason short, human-readable rejection reason
     */
    @Override
    public void publish(String sourceTopic, String key, String value, String reason) {
        String dltTopic = sourceTopic + DLT_SUFFIX;
        ProducerRecord<String, String> dltRecord = new ProducerRecord<>(dltTopic, key, value);
        dltRecord.headers()
                .add(HEADER_ORIGINAL_TOPIC, sourceTopic.getBytes(StandardCharsets.UTF_8))
                .add(HEADER_REASON, reason.getBytes(StandardCharsets.UTF_8));
        stringKafkaTemplate.send(dltRecord);
        log.warn("Sent malformed event from {} to {} (reason={})", sourceTopic, dltTopic, reason);
    }
}
