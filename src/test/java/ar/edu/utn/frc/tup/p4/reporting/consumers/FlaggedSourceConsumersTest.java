package ar.edu.utn.frc.tup.p4.reporting.consumers;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Checks that the Sprint 2 sources (S7 7.5) only exist when their flag is on,
 * and that each one delegates to the shared ingestion with its own team.
 */
class FlaggedSourceConsumersTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(RawEnvelopeIngestor.class, () -> Mockito.mock(RawEnvelopeIngestor.class))
            .withUserConfiguration(EconomyTransactionConsumer.class, SandboxEventConsumer.class);

    @Test
    @DisplayName("Sin flags no se crea ningún listener de T08 ni de T10")
    void context_flagsOff_createsNoListener() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(EconomyTransactionConsumer.class);
            assertThat(context).doesNotHaveBean(SandboxEventConsumer.class);
        });
    }

    @Test
    @DisplayName("Con el flag de T08 solo se crea el listener de economy.transactions")
    void context_t08FlagOn_createsOnlyEconomyListener() {
        contextRunner.withPropertyValues("ingestion.sources.t08.enabled=true").run(context -> {
            assertThat(context).hasSingleBean(EconomyTransactionConsumer.class);
            assertThat(context).doesNotHaveBean(SandboxEventConsumer.class);
        });
    }

    @Test
    @DisplayName("Con el flag de T10 solo se crea el listener de sandbox.events")
    void context_t10FlagOn_createsOnlySandboxListener() {
        contextRunner.withPropertyValues("ingestion.sources.t10.enabled=true").run(context -> {
            assertThat(context).hasSingleBean(SandboxEventConsumer.class);
            assertThat(context).doesNotHaveBean(EconomyTransactionConsumer.class);
        });
    }

    @Test
    @DisplayName("El listener de T08 delega con su tema y su nombre de consumer")
    void onEconomyTransaction_delegatesWithT08() {
        // GIVEN
        RawEnvelopeIngestor ingestor = mock(RawEnvelopeIngestor.class);
        ConsumerRecord<String, String> record = new ConsumerRecord<>("economy.transactions", 0, 0L, "k", "{}");

        // WHEN
        new EconomyTransactionConsumer(ingestor).onEconomyTransaction(record);

        // THEN
        verify(ingestor).ingest(record, EconomyTransactionConsumer.SOURCE_TEAM,
                EconomyTransactionConsumer.CONSUMER_NAME);
    }

    @Test
    @DisplayName("El listener de T10 delega con su tema y su nombre de consumer")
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
