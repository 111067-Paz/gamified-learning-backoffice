package ar.edu.utn.frc.tup.p4.administration.configs.audit;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Settings of the administrative audit stream (app.audit prefix, 06B-T4).
 * The topic is the one ratified with T01 and T11 (CONTRATOS_MAPEO_TOPICS v3).
 */
@Getter
@Setter
@NoArgsConstructor
@Component
@ConfigurationProperties(prefix = "app.audit")
public class AuditProperties {

    /** Topic shared with T01 when app.audit.topic is missing or blank. */
    public static final String DEFAULT_TOPIC = "identity.audit.events";

    /** Kafka topic of the administrative audit events. */
    private String topic = DEFAULT_TOPIC;

    /**
     * Topic to publish to; a blank value never reaches the outbox, which
     * would otherwise fall back to administration.events.
     *
     * @return the configured topic, trimmed, or the default one
     */
    public String resolvedTopic() {
        return StringUtils.hasText(topic) ? topic.trim() : DEFAULT_TOPIC;
    }
}
