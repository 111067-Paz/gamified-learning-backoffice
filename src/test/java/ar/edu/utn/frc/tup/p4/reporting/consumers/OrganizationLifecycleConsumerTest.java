package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.repositories.OrganizationStatusRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OrganizationLifecycleConsumerTest {

    private static final UUID ORGANIZATION_ID = UUID.fromString("00000000-0000-4000-8000-0000000000b2");
    private static final Instant OCCURRED_AT = Instant.parse("2026-10-18T12:00:00Z");

    @Mock
    private OrganizationStatusRepository repository;

    private OrganizationLifecycleConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new OrganizationLifecycleConsumer(new ObjectMapper().findAndRegisterModules(), repository);
    }

    @Test
    void onOrganizationEvent_validSuspension_persistsSuspendedStatus() {
        // GIVEN
        ConsumerRecord<String, String> record = record(ORGANIZATION_ID.toString(),
                "tema-01-users-service", ORGANIZATION_ID.toString(), "SUSPENDED");

        // WHEN
        consumer.onOrganizationEvent(record);

        // THEN
        verify(repository).apply(ORGANIZATION_ID, "SUSPENDED", OCCURRED_AT);
    }

    @Test
    void onOrganizationEvent_mismatchedPayload_doesNotChangeStatus() {
        // GIVEN
        ConsumerRecord<String, String> record = record(ORGANIZATION_ID.toString(),
                "tema-01-users-service", UUID.randomUUID().toString(), "SUSPENDED");

        // WHEN
        consumer.onOrganizationEvent(record);

        // THEN
        verify(repository, never()).apply(ORGANIZATION_ID, "SUSPENDED", OCCURRED_AT);
    }

    @Test
    void onOrganizationEvent_otherProducer_doesNotChangeStatus() {
        // GIVEN
        ConsumerRecord<String, String> record = record(ORGANIZATION_ID.toString(),
                "other-producer", ORGANIZATION_ID.toString(), "SUSPENDED");

        // WHEN
        consumer.onOrganizationEvent(record);

        // THEN
        verify(repository, never()).apply(ORGANIZATION_ID, "SUSPENDED", OCCURRED_AT);
    }

    @Test
    void onOrganizationEvent_mismatchedHeader_doesNotChangeStatus() {
        // GIVEN
        ConsumerRecord<String, String> record = record(ORGANIZATION_ID.toString(),
                "tema-01-users-service", ORGANIZATION_ID.toString(), "SUSPENDED");
        record.headers().add("organization_id", UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));

        // WHEN
        consumer.onOrganizationEvent(record);

        // THEN
        verify(repository, never()).apply(ORGANIZATION_ID, "SUSPENDED", OCCURRED_AT);
    }

    private ConsumerRecord<String, String> record(String key, String producer, String payloadOrganization,
                                                   String status) {
        String json = "{" + "\"event_id\":\"" + UUID.randomUUID() + "\","
                + "\"event_type\":\"ORGANIZATION_SUSPENDED\",\"event_version\":1,"
                + "\"timestamp\":\"" + OCCURRED_AT + "\",\"producer\":\"" + producer + "\","
                + "\"organization_id\":\"" + ORGANIZATION_ID + "\",\"payload\":{"
                + "\"organization_id\":\"" + payloadOrganization + "\",\"status\":\"" + status + "\"}}";
        return new ConsumerRecord<>("users.events", 0, 1L, key, json);
    }
}
