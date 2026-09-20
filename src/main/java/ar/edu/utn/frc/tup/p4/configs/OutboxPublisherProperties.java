package ar.edu.utn.frc.tup.p4.configs;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Settings of the Outbox publisher (outbox.publisher prefix).
 */
@Getter
@Setter
@NoArgsConstructor
@Component
@ConfigurationProperties(prefix = "outbox.publisher")
public class OutboxPublisherProperties {

    /** Destination topic of the administration domain events. */
    private String topic;

    /** Maximum number of rows published per cycle. */
    private int batchSize;

    /** Maximum wait for the broker acknowledgement, in ms. */
    private long sendTimeoutMs;
}
