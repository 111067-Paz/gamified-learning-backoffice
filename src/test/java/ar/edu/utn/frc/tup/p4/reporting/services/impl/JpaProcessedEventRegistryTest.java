package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.ProcessedEvent;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ProcessedEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JpaProcessedEventRegistryTest {

    private static final String EVENT_ID = "evt-1";
    private static final String EVENT_TYPE = "CHALLENGE_COMPLETED";
    private static final String SOURCE_TOPIC = "challenges.results";
    private static final String CONSUMER = "challenges-results-consumer";

    @Mock
    private ProcessedEventRepository processedEventRepository;

    @Captor
    private ArgumentCaptor<ProcessedEvent> processedEventCaptor;

    private JpaProcessedEventRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new JpaProcessedEventRegistry(processedEventRepository);
    }

    @Test
    @DisplayName("A brand new event is saved and accepted")
    void shouldProcess_newEvent_savesAndAccepts() {
        // GIVEN
        when(processedEventRepository.existsByConsumerAndEventId(CONSUMER, EVENT_ID)).thenReturn(false);

        // WHEN
        boolean accepted = registry.shouldProcess(EVENT_ID, EVENT_TYPE, SOURCE_TOPIC, CONSUMER);

        // THEN
        assertThat(accepted).isTrue();
        verify(processedEventRepository).save(processedEventCaptor.capture());
        ProcessedEvent saved = processedEventCaptor.getValue();
        assertThat(saved.getConsumer()).isEqualTo(CONSUMER);
        assertThat(saved.getEventId()).isEqualTo(EVENT_ID);
        assertThat(saved.getEventType()).isEqualTo(EVENT_TYPE);
        assertThat(saved.getSourceTopic()).isEqualTo(SOURCE_TOPIC);
    }

    @Test
    @DisplayName("An event already recorded for that consumer is discarded without saving")
    void shouldProcess_alreadyProcessed_discardsWithoutSaving() {
        // GIVEN
        when(processedEventRepository.existsByConsumerAndEventId(CONSUMER, EVENT_ID)).thenReturn(true);

        // WHEN
        boolean accepted = registry.shouldProcess(EVENT_ID, EVENT_TYPE, SOURCE_TOPIC, CONSUMER);

        // THEN
        assertThat(accepted).isFalse();
        verify(processedEventRepository, never()).save(any());
    }

    @Test
    @DisplayName("A unique-constraint race propagates so the consumer fails and the redelivery is deduplicated")
    void shouldProcess_uniqueConstraintRace_propagates() {
        // GIVEN
        when(processedEventRepository.existsByConsumerAndEventId(CONSUMER, EVENT_ID)).thenReturn(false);
        when(processedEventRepository.save(any()))
                .thenThrow(new DataIntegrityViolationException("uk_processed_event_consumer_event"));

        // WHEN / THEN
        assertThatThrownBy(() -> registry.shouldProcess(EVENT_ID, EVENT_TYPE, SOURCE_TOPIC, CONSUMER))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("A blank or null event id is never accepted, and never reaches the repository")
    void shouldProcess_blankEventId_neverAccepts() {
        assertThat(registry.shouldProcess("", EVENT_TYPE, SOURCE_TOPIC, CONSUMER)).isFalse();
        assertThat(registry.shouldProcess(null, EVENT_TYPE, SOURCE_TOPIC, CONSUMER)).isFalse();
        verify(processedEventRepository, never()).existsByConsumerAndEventId(any(), any());
    }

    @Test
    @DisplayName("A blank or null consumer is never accepted, and never reaches the repository")
    void shouldProcess_blankConsumer_neverAccepts() {
        assertThat(registry.shouldProcess(EVENT_ID, EVENT_TYPE, SOURCE_TOPIC, "")).isFalse();
        assertThat(registry.shouldProcess(EVENT_ID, EVENT_TYPE, SOURCE_TOPIC, null)).isFalse();
        verify(processedEventRepository, never()).existsByConsumerAndEventId(any(), any());
    }
}
