package ar.edu.utn.frc.tup.p4.reporting.consumers;

import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumer of {@code sandbox.events} (T10), S7 7.5. Off unless
 * {@code ingestion.sources.t10.enabled=true}: the contract is for Sprint 2.
 */
@Component
@ConditionalOnProperty(name = "ingestion.sources.t10.enabled", havingValue = "true")
@RequiredArgsConstructor
public class SandboxEventConsumer {

    /** Source team code recorded in the ingestion counters (roadmap). */
    static final String SOURCE_TEAM = "T10";

    /** Logical consumer name recorded in the idempotency registry. */
    static final String CONSUMER_NAME = "sandbox-events-consumer";

    /** Shared envelope-only ingestion. */
    private final RawEnvelopeIngestor rawEnvelopeIngestor;

    /**
     * Handles a raw Kafka record from {@code sandbox.events}.
     *
     * @param record the Kafka record (value = envelope)
     */
    @KafkaListener(
            topics = "${ingestion.topics.sandbox-events}",
            groupId = "${ingestion.consumer.group-id}")
    @Transactional
    public void onSandboxEvent(ConsumerRecord<String, String> record) {
        rawEnvelopeIngestor.ingest(record, SOURCE_TEAM, CONSUMER_NAME);
    }
}
