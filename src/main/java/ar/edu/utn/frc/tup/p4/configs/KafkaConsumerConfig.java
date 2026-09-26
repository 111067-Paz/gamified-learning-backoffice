package ar.edu.utn.frc.tup.p4.configs;

import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;

/**
 * Enables the KafkaListener processing for the Backoffice consumers.
 */
@Configuration
@EnableKafka
public class KafkaConsumerConfig {
}
