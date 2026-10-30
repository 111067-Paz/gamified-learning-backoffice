package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Enables the KafkaListener processing for the Backoffice consumers and sets
 * what happens when a listener throws: retry with a growing wait, then the
 * Dead Letter Topic of the source topic, never a silent skip. Retrying is
 * safe because the consumers deduplicate by event id.
 */
@Slf4j
@Configuration
@EnableKafka
public class KafkaConsumerConfig {

    /** Longest reason kept in the DLT header. */
    static final int REASON_MAX_LENGTH = 200;

    /**
     * Retries a failing record with exponential wait, then sends it to the DLT.
     *
     * @param deadLetterPublisher publisher of the source topic's DLT
     * @param environment source of the ingestion.listener.retry.* settings
     * @return the handler Spring Boot applies to every listener container
     */
    @Bean
    public DefaultErrorHandler kafkaListenerErrorHandler(DeadLetterPublisher deadLetterPublisher,
                                                         Environment environment) {
        String prefix = "ingestion.listener.retry.";
        ExponentialBackOff backOff = new ExponentialBackOff(
                environment.getProperty(prefix + "initial-interval-ms", Long.class, 1000L),
                environment.getProperty(prefix + "multiplier", Double.class, 2.0));
        backOff.setMaxInterval(environment.getProperty(prefix + "max-interval-ms", Long.class, 30000L));
        backOff.setMaxAttempts(environment.getProperty(prefix + "max-retries", Integer.class, 4));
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
