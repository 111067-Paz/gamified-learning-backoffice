package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.reporting.consumers.IngestionFailureRecoverer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Enables the KafkaListener processing for the Backoffice consumers.
 */
@Configuration
@EnableKafka
public class KafkaConsumerConfig {

    /** Pause between deliveries of a failing record: none, as by default. */
    static final long RETRY_INTERVAL_MS = 0L;

    /** Redeliveries after the first: 10 deliveries in all, as by default. */
    static final long MAX_RETRIES = 9L;

    // Spring Boot hands this bean to the default listener container factory.
    // Same retries as the error handler it replaces; the only change is the
    // last step: the skipped record is logged and, when it is a reporting
    // one, recorded in ingestion_failure for the ingestion monitor.
    /**
     * Error handler of every @KafkaListener.
     *
     * @param recoverer records the skipped reporting records
     * @return the error handler
     */
    @Bean
    public CommonErrorHandler kafkaErrorHandler(IngestionFailureRecoverer recoverer) {
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(RETRY_INTERVAL_MS, MAX_RETRIES));
        handler.setRetryListeners(recoverer);
        return handler;
    }
}
