package ar.edu.utn.frc.tup.p4.reporting.services.risk;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties holding threshold values for academic risk calculation.
 */
@Component
@ConfigurationProperties(prefix = "reporting.risk")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RiskProperties {

    /** Days of inactivity to trigger RED risk level. Default: 10 days. */
    private int redInactivityDays = 10;

    /** Days of inactivity to trigger YELLOW risk level. Default: 5 days. */
    private int yellowInactivityDays = 5;

    /** Failure rate percentage (failed / attempts * 100) to trigger RED risk level. Default: 60%. */
    private double redFailureRate = 60.0;

    /** Failure rate percentage to trigger YELLOW risk level. Default: 40%. */
    private double yellowFailureRate = 40.0;

    /** Approval rate percentage (passed / attempts * 100) to qualify for GREEN risk level. Default: 70%. */
    private double greenApprovalRate = 70.0;

    /** Minimum number of challenge attempts required to evaluate approval/failure rates. Default: 3. */
    private int minAttempts = 3;

    /** Feature flag to enable/disable evaluation of lives exhausted from T08 bank events. Default: false. */
    private boolean livesExhaustedEnabled = false;

    /** Destination topic for high risk student notification events. Default: notifications.events. */
    private String notificationEventsTopic = "notifications.events";
}
