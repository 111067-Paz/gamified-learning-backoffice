package ar.edu.utn.frc.tup.p4.reporting.consumers;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import org.junit.jupiter.api.Tag;

/**
 * Checks that the Sprint 2 sources (S7 7.5) only exist when their flag is on,
 * and that each one delegates to the shared ingestion with its own team.
 */
@Tag("unit")
class FlaggedSourceConsumersTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(RawEnvelopeIngestor.class, () -> Mockito.mock(RawEnvelopeIngestor.class))
            .withUserConfiguration(EconomyTransactionConsumer.class, SandboxEventConsumer.class);

    @Test
@DisplayName("Without flags no T08 or T10 listener is created")
    void context_flagsOff_createsNoListener() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(EconomyTransactionConsumer.class);
            assertThat(context).doesNotHaveBean(SandboxEventConsumer.class);
        });
    }

    @Test
    @DisplayName("With the T08 flag only the accounting.events listener is created")
    void context_t08FlagOn_createsOnlyEconomyListener() {
        contextRunner.withPropertyValues("ingestion.sources.t08.enabled=true").run(context -> {
            assertThat(context).hasSingleBean(EconomyTransactionConsumer.class);
            assertThat(context).doesNotHaveBean(SandboxEventConsumer.class);
        });
    }

    @Test
    @DisplayName("With the T10 flag only the sandbox.events listener is created")
    void context_t10FlagOn_createsOnlySandboxListener() {
        contextRunner.withPropertyValues("ingestion.sources.t10.enabled=true").run(context -> {
            assertThat(context).hasSingleBean(SandboxEventConsumer.class);
            assertThat(context).doesNotHaveBean(EconomyTransactionConsumer.class);
        });
    }

    @Test
    @DisplayName("The T08 listener delegates with its topic and consumer name")
    void onEconomyTransaction_delegatesWithT08() {
        // GIVEN
        RawEnvelopeIngestor ingestor = mock(RawEnvelopeIngestor.class);
        ConsumerRecord<String, String> record = new ConsumerRecord<>("accounting.events", 0, 0L, "k", "{}");

        // WHEN
        new EconomyTransactionConsumer(ingestor).onEconomyTransaction(record);

        // THEN
        verify(ingestor).ingest(record, EconomyTransactionConsumer.SOURCE_TEAM,
                EconomyTransactionConsumer.CONSUMER_NAME);
    }

    @Test
    @DisplayName("The T10 listener delegates with its topic and consumer name")
    void onSandboxEvent_delegatesWithT10() {
        // GIVEN
        RawEnvelopeIngestor ingestor = mock(RawEnvelopeIngestor.class);
        ConsumerRecord<String, String> record = new ConsumerRecord<>("sandbox.events", 0, 0L, "k", "{}");

        // WHEN
        new SandboxEventConsumer(ingestor).onSandboxEvent(record);

        // THEN
        verify(ingestor).ingest(record, SandboxEventConsumer.SOURCE_TEAM, SandboxEventConsumer.CONSUMER_NAME);
    }
}
