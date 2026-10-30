package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Enables the KafkaListener processing for the Backoffice consumers and sets
 * what happens when a listener throws.
 *
 * <p>Spring Boot picks the {@link DefaultErrorHandler} bean up for every
 * listener. Without it a database that fails for a minute made the default
 * handler retry a few times in a row and then skip the record for good. Now a
 * failing record is retried with a growing wait and, if it still fails, goes
 * to the Dead Letter Topic of its source topic, where it can be reprocessed.
 * Retrying is safe: the consumers deduplicate by event id.</p>
 */
@Slf4j
@Configuration
@EnableKafka
public class KafkaConsumerConfig {

    /** Longest reason kept in the DLT header. */
    static final int REASON_MAX_LENGTH = 200;

    /**
     * Retries a failing record with exponential wait and then sends it to the DLT.
     *
     * @param deadLetterPublisher publisher of the source topic's DLT
     * @param maxRetries retries after the first failure
     * @param initialIntervalMs wait before the first retry, in milliseconds
     * @param multiplier growth of the wait between retries
     * @param maxIntervalMs longest wait between retries, in milliseconds
     * @return the handler Spring Boot applies to every listener container
     */
    @Bean
    public DefaultErrorHandler kafkaListenerErrorHandler(
            DeadLetterPublisher deadLetterPublisher,
            @Value("${ingestion.listener.retry.max-retries:4}") int maxRetries,
            @Value("${ingestion.listener.retry.initial-interval-ms:1000}") long initialIntervalMs,
            @Value("${ingestion.listener.retry.multiplier:2.0}") double multiplier,
            @Value("${ingestion.listener.retry.max-interval-ms:30000}") long maxIntervalMs) {
        ExponentialBackOff backOff = new ExponentialBackOff(initialIntervalMs, multiplier);
        backOff.setMaxInterval(maxIntervalMs);
        backOff.setMaxAttempts(maxRetries);
        return new DefaultErrorHandler(deadLetterRecoverer(deadLetterPublisher), backOff);
    }

    /**
     * Sends the record that kept failing to the DLT of its topic. If that send
     * fails too, the exception makes the container retry the record instead
     * of losing it.
     *
     * @param deadLetterPublisher publisher of the source topic's DLT
     * @return the recoverer the error handler calls once the retries are over
     */
    static ConsumerRecordRecoverer deadLetterRecoverer(DeadLetterPublisher deadLetterPublisher) {
        return (ConsumerRecord<?, ?> record, Exception failure) -> {
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            String value = record.value() == null ? null : record.value().toString();
            String key = record.key() == null ? null : record.key().toString();
            log.error("Listener failed on {}-{}@{}: {}", record.topic(), record.partition(),
                    record.offset(), cause.toString());
            deadLetterPublisher.publish(record.topic(), key, value, reasonOf(cause));
        };
    }

    private static String reasonOf(Throwable cause) {
        String reason = "listener-failed: " + cause.getClass().getSimpleName();
        if (cause.getMessage() != null) {
            reason += " " + cause.getMessage().replaceAll("[\\r\\n]+", " ");
        }
        return reason.length() > REASON_MAX_LENGTH ? reason.substring(0, REASON_MAX_LENGTH) : reason;
    }
}
