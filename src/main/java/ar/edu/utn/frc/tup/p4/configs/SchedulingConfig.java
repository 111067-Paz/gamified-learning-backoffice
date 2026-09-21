package ar.edu.utn.frc.tup.p4.configs;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables scheduled tasks (the Outbox publisher).
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
