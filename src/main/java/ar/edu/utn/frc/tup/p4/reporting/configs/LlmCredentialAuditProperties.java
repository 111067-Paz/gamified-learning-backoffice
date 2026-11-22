package ar.edu.utn.frc.tup.p4.reporting.configs;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Controls T07 provider credential audit projection. */
@Getter
@Setter
@NoArgsConstructor
@Component
@ConfigurationProperties(prefix = "audit.llm-credential-events")
public class LlmCredentialAuditProperties {

    /** Whether T07 provider credential events are projected into the audit trail. */
    private boolean enabled = true;
}
