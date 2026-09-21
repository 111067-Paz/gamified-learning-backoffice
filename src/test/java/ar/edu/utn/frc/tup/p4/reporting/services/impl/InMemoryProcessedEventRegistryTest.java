package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryProcessedEventRegistryTest {

    private final ProcessedEventRegistry registry = new InMemoryProcessedEventRegistry();

    @Test
    @DisplayName("A brand new event is accepted")
    void shouldProcess_newEvent_accepts() {
        assertThat(registry.shouldProcess("evt-1", "challenge-events-consumer")).isTrue();
    }

    @Test
    @DisplayName("The same event id for the same consumer is discarded the second time")
    void shouldProcess_duplicateEventIdSameConsumer_discardsIt() {
        // GIVEN
        registry.shouldProcess("evt-1", "challenge-events-consumer");

        // WHEN
        boolean accepted = registry.shouldProcess("evt-1", "challenge-events-consumer");

        // THEN
        assertThat(accepted).isFalse();
    }

    @Test
    @DisplayName("The same event id for a different consumer is accepted independently")
    void shouldProcess_sameEventIdDifferentConsumer_acceptsIndependently() {
        // GIVEN
        registry.shouldProcess("evt-1", "challenge-events-consumer");

        // WHEN
        boolean accepted = registry.shouldProcess("evt-1", "course-events-consumer");

        // THEN
        assertThat(accepted).isTrue();
    }

    @Test
    @DisplayName("A blank or null event id is never accepted")
    void shouldProcess_blankEventId_neverAccepts() {
        assertThat(registry.shouldProcess("", "challenge-events-consumer")).isFalse();
        assertThat(registry.shouldProcess(null, "challenge-events-consumer")).isFalse();
    }

    @Test
    @DisplayName("A blank or null consumer is never accepted")
    void shouldProcess_blankConsumer_neverAccepts() {
        assertThat(registry.shouldProcess("evt-1", "")).isFalse();
        assertThat(registry.shouldProcess("evt-1", null)).isFalse();
    }
}
