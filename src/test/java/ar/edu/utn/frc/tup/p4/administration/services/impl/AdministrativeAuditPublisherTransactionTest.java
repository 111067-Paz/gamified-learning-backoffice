package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxStatus;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditPublisher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestConstructor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JPA tests of the administrative audit publisher (S2 2.3) over the real
 * outbox: the row lands on identity.audit with the six-field envelope.
 */
@DataJpaTest
@Import({DomainEventOutboxImpl.class, AdministrativeAuditPublisherImpl.class,
        AdministrativeAuditPublisherTransactionTest.JsonConfig.class})
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@DisplayName("JPA tests for AdministrativeAuditPublisherImpl")
class AdministrativeAuditPublisherTransactionTest {

    /** Publisher under test, proxied by Spring transactions. */
    private final AdministrativeAuditPublisher publisher;

    /** Real outbox repository over H2. */
    private final OutboxMessageRepository outboxMessageRepository;

    /** Mapper used to read back the stored envelope. */
    private final ObjectMapper objectMapper;

    AdministrativeAuditPublisherTransactionTest(AdministrativeAuditPublisher publisher,
                                                OutboxMessageRepository outboxMessageRepository,
                                                ObjectMapper objectMapper) {
        this.publisher = publisher;
        this.outboxMessageRepository = outboxMessageRepository;
        this.objectMapper = objectMapper;
    }

    @AfterEach
    void cleanOutbox() {
        // The non-transactional test commits its row, so clean it explicitly.
        outboxMessageRepository.deleteAll();
    }

    private static AdministrativeAuditEventDto event(String targetKey) {
        return AdministrativeAuditEventDto.builder()
                .action("LLM_MODEL_ACTIVATED")
                .target("LLM_MODEL")
                .targetKey(targetKey)
                .oldValue(Map.of("status", "APPROVED"))
                .newValue(Map.of("status", "ACTIVE"))
                .actorId("usr-admin-1")
                .actorRole("ADMIN")
                .build();
    }

    @Test
    @DisplayName("Inside the caller transaction the row goes to identity.audit with the full envelope")
    void publish_insideTransaction_persistsRowOnAuditTopic() throws Exception {
        // WHEN
        publisher.publish(event("model-7"));

        // THEN
        List<OutboxMessage> rows = outboxMessageRepository.findAll();
        assertEquals(1, rows.size());
        OutboxMessage row = rows.get(0);
        assertEquals(OutboxStatus.PENDING, row.getStatus());
        assertEquals("identity.audit", row.getTopic());
        assertEquals("usr-admin-1", row.getParamKey());
        assertEquals("LLM_MODEL", row.getAggregateType());
        assertEquals("model-7", row.getAggregateId());
        assertEquals("LLM_MODEL_ACTIVATED", row.getEventType());

        JsonNode envelope = objectMapper.readTree(row.getPayload());
        assertEquals(6, envelope.size());
        assertTrue(envelope.has("eventId"));
        assertTrue(envelope.has("timestamp"));
        assertEquals("LLM_MODEL_ACTIVATED", envelope.get("eventType").asText());
        assertEquals(1, envelope.get("eventVersion").asInt());
        assertEquals("tema-12-backoffice-service", envelope.get("producer").asText());
        JsonNode payload = envelope.get("payload");
        assertEquals("LLM_MODEL", payload.get("target").asText());
        assertEquals("model-7", payload.get("targetKey").asText());
        assertEquals("APPROVED", payload.get("oldValue").get("status").asText());
        assertEquals("ACTIVE", payload.get("newValue").get("status").asText());
        assertEquals("ADMIN", payload.get("actorRole").asText());
        assertFalse(payload.has("clientIp"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Without a caller transaction the publisher opens its own and the row is committed")
    void publish_withoutCallerTransaction_opensOwnTransaction() {
        // WHEN
        publisher.publish(event("model-8"));

        // THEN
        List<OutboxMessage> rows = outboxMessageRepository.findAll();
        assertEquals(1, rows.size());
        assertEquals("model-8", rows.get(0).getAggregateId());
        assertEquals("identity.audit", rows.get(0).getTopic());
    }

    /** Provides the JSON mapper that the JPA test slice does not create. */
    @TestConfiguration
    static class JsonConfig {

        /**
         * Plain Jackson mapper for the test slice.
         * @return the mapper
         */
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
