package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestionCounterRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ProcessedEventRepository;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests of the reporting consumers (US-08): a real PostgreSQL and
 * a real Kafka broker exercise the ingest of a new event, the discard of a
 * duplicate, the dead-lettering of a malformed one and the flag that keeps an
 * optional source off. Only the shared envelope is assumed; payloads are raw.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ConsumerIngestionIntegrationTest {

    /** Topic of the always-on challenge consumer (T03). */
    private static final String CHALLENGES_TOPIC = "challenges.events";

    /** Topic of the flag-gated economy consumer (T08, off by default). */
    private static final String ACCOUNTING_TOPIC = "accounting.events";

    /** Dead Letter Topic of the challenge topic. */
    private static final String CHALLENGES_DLT = CHALLENGES_TOPIC + ".DLT";

    /** Maximum wait while polling the broker, in milliseconds. */
    private static final long POLL_TIMEOUT_MS = 20_000L;

    /** Real PostgreSQL instance. */
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    /** Real Kafka broker. */
    @Container
    private static final ConfluentKafkaContainer KAFKA =
            new ConfluentKafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0"));

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.producer.key-serializer", StringSerializer.class::getName);
        registry.add("spring.kafka.producer.value-serializer", StringSerializer.class::getName);
        registry.add("spring.kafka.consumer.auto-offset-reset", () -> "earliest");
    }

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private IngestionCounterRepository counterRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @Test
    @DisplayName("a valid challenge event is ingested and counted as processed")
    void onChallengeEvent_validEnvelope_ingestsAndCounts() {
        // GIVEN a valid CHALLENGE_COMPLETED envelope
        String eventId = UUID.randomUUID().toString();

        // WHEN it is published to challenges.events
        publish(CHALLENGES_TOPIC, "s-1", envelope(eventId, "CHALLENGE_COMPLETED",
                "{\"courseId\":\"c-1\",\"xpGanada\":10,\"nivel\":2}"));

        // THEN it is stored and the T03 counter counts one processed event
        assertThat(await(() -> processedEventRepository.existsById(UUID.fromString(eventId)))).isTrue();
        assertThat(await(() -> counterOf("T03").filter(c -> c.getEventsProcessed() >= 1).isPresent())).isTrue();
    }

    @Test
    @DisplayName("a repeated event id is discarded as a duplicate")
    void onChallengeEvent_sameEventId_discardsDuplicate() {
        // GIVEN the same envelope published twice
        String eventId = UUID.randomUUID().toString();
        String value = envelope(eventId, "CHALLENGE_COMPLETED", "{\"courseId\":\"c-1\",\"xpGanada\":10,\"nivel\":2}");

        // WHEN both records arrive
        publish(CHALLENGES_TOPIC, "s-1", value);
        publish(CHALLENGES_TOPIC, "s-1", value);

        // THEN one is processed and the other is discarded
        assertThat(await(() -> counterOf("T03").filter(c -> c.getDuplicatesDiscarded() >= 1).isPresent())).isTrue();
        assertThat(await(() -> counterOf("T03").filter(c -> c.getEventsProcessed() >= 1).isPresent())).isTrue();
    }

    @Test
    @DisplayName("a malformed envelope goes to the dead letter topic")
    void onChallengeEvent_malformedEnvelope_deadLetters() {
        // GIVEN a record that is not JSON
        // WHEN it is published to challenges.events
        publish(CHALLENGES_TOPIC, "s-1", "this is not json");

        // THEN it lands on challenges.events.DLT and the counter dead-letters it
        assertThat(await(() -> counterOf("T03").filter(c -> c.getDeadLettered() >= 1).isPresent())).isTrue();
        assertThat(await(() -> dltCount(CHALLENGES_DLT) >= 1)).isTrue();
    }

    @Test
    @DisplayName("with the flag off an optional source is never consumed")
    void onEconomyEvent_flagOff_doesNotConsume() {
        // GIVEN the T08 flag is off (default)
        String eventId = UUID.randomUUID().toString();

        // WHEN a valid accounting event is published
        publish(ACCOUNTING_TOPIC, "s-1", envelope(eventId, "BALANCE_CREDITED",
                "{\"studentId\":\"u-1\",\"courseId\":\"c-1\",\"amount\":100,\"totalBalance\":350}"));

        // THEN no T08 counter exists and the event is not stored
        assertThat(await(() -> counterOf("T08").isEmpty())).isTrue();
        assertThat(processedEventRepository.existsById(UUID.fromString(eventId))).isFalse();
    }

    /**
     * Publishes a record to a topic.
     *
     * @param topic the topic
     * @param key the partition key
     * @param value the envelope text
     */
    private void publish(String topic, String key, String value) {
        kafkaTemplate.send(topic, key, value).join();
    }

    /**
     * Builds a 6-field envelope around a raw payload.
     *
     * @param eventId the event id
     * @param eventType the event type
     * @param payloadJson the raw payload
     * @return the envelope text
     */
    private static String envelope(String eventId, String eventType, String payloadJson) {
        return "{"
                + "\"eventId\":\"" + eventId + "\","
                + "\"eventType\":\"" + eventType + "\","
                + "\"eventVersion\":1,"
                + "\"timestamp\":\"2026-10-04T15:00:00Z\","
                + "\"producer\":\"tema-03-desafios\","
                + "\"payload\":" + payloadJson
                + "}";
    }

    /**
     * Reads the ingestion counter of a source team, if any.
     *
     * @param team the source team
     * @return the counter
     */
    private Optional<IngestionCounter> counterOf(String team) {
        return counterRepository.findAllByOrderBySourceTeamAsc().stream()
                .filter(counter -> counter.getSourceTeam().equals(team))
                .findFirst();
    }

    /**
     * Consumes the DLT topic and returns how many records it holds.
     *
     * @param topic the DLT topic
     * @return the record count
     */
    private long dltCount(String topic) {
        try (KafkaConsumer<String, String> consumer = newConsumer()) {
            consumer.subscribe(List.of(topic));
            consumer.poll(Duration.ofMillis(500));
            ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(POLL_TIMEOUT_MS));
            return records.count();
        }
    }

    /**
     * Creates a consumer for the DLT topic.
     *
     * @return the consumer
     */
    private KafkaConsumer<String, String> newConsumer() {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "consumer-it-" + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        return new KafkaConsumer<>(properties);
    }

    /**
     * Polls a condition until it holds or the timeout is reached.
     *
     * @param condition the condition
     * @return whether the condition held
     */
    private boolean await(BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + POLL_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return true;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return condition.getAsBoolean();
    }
}