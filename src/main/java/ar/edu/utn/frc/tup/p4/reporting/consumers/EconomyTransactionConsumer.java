package ar.edu.utn.frc.tup.p4.reporting.consumers;

import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumer of {@code economy.transactions} (T08), S7 7.5. Off unless
 * {@code ingestion.sources.t08.enabled=true}: the contract is for Sprint 2.
 */
@Component
@ConditionalOnProperty(name = "ingestion.sources.t08.enabled", havingValue = "true")
@RequiredArgsConstructor
public class EconomyTransactionConsumer {

    /** Source team code recorded in the ingestion counters (bank). */
    static final String SOURCE_TEAM = "T08";

    /** Logical consumer name recorded in the idempotency registry. */
    static final String CONSUMER_NAME = "economy-transactions-consumer";

    /** Shared envelope-only ingestion. */
    private final RawEnvelopeIngestor rawEnvelopeIngestor;

    /**
     * Handles a raw Kafka record from {@code economy.transactions}.
     *
     * @param record the Kafka record (value = envelope)
     */
    @KafkaListener(
            topics = "${ingestion.topics.economy-transactions}",
            groupId = "${ingestion.consumer.group-id}")
    @Transactional
    public void onEconomyTransaction(ConsumerRecord<String, String> record) {
        rawEnvelopeIngestor.ingest(record, SOURCE_TEAM, CONSUMER_NAME);
    }
}
