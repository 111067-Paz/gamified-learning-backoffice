package ar.edu.utn.frc.tup.p4.reporting.consumers;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

// Practical challenges (T05) have no domain topic of their own: practice-service
// publishes on challenges.events next to the challenge engine (Skill Hub
// challenge-engine-kafka-events v1 asks consumers to filter by producer). A
// second listener on that topic in the same group would split its partitions
// with ChallengeEventConsumer, so that consumer hands T05 records over here.
/**
 * Ingestion of the practical challenge events (T05) found on
 * {@code challenges.events}, 08-T1. Off unless
 * {@code ingestion.sources.t05.enabled=true}: the contract (C5) is not
 * signed yet. While off, the T05 records are dropped instead of being
 * counted as challenge engine (T03) events.
 */
@Slf4j
@Component
public class PracticeChallengeIngestor {

    /** Source team code recorded in the ingestion counters (practical challenges). */
    static final String SOURCE_TEAM = "T05";

    /** Logical consumer name recorded in the idempotency registry. */
    static final String CONSUMER_NAME = "practice-challenges-consumer";

    /** Producer names of T05: tema-05-... (platform) or THEME-05-... (as the engine spells it). */
    private static final Pattern PRACTICE_PRODUCER = Pattern.compile("^(tema|theme)-05-.+");

    /** Shared envelope-only ingestion. */
    private final RawEnvelopeIngestor rawEnvelopeIngestor;

    /** Whether the T05 records are stored. */
    private final boolean enabled;

    /**
     * Creates the T05 ingestion.
     *
     * @param rawEnvelopeIngestor shared envelope-only ingestion
     * @param enabled value of {@code ingestion.sources.t05.enabled}
     */
    public PracticeChallengeIngestor(RawEnvelopeIngestor rawEnvelopeIngestor,
            @Value("${ingestion.sources.t05.enabled:false}") boolean enabled) {
        this.rawEnvelopeIngestor = rawEnvelopeIngestor;
        this.enabled = enabled;
    }

    /**
     * Tells whether an envelope was published by practice-service.
     *
     * @param producer producer of the envelope, may be null
     * @return true for a T05 producer
     */
    public boolean isPracticeProducer(String producer) {
        return producer != null && PRACTICE_PRODUCER.matcher(producer.strip().toLowerCase(Locale.ROOT)).matches();
    }

    /**
     * Stores a T05 record, or drops it while the source is off.
     *
     * @param record the Kafka record (value = envelope)
     */
    public void ingest(ConsumerRecord<String, String> record) {
        if (!enabled) {
            log.debug("Dropped T05 record on {} partition={} offset={}: source off",
                    record.topic(), record.partition(), record.offset());
            return;
        }
        rawEnvelopeIngestor.ingest(record, SOURCE_TEAM, CONSUMER_NAME);
    }
}
