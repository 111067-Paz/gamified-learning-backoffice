package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestionCounterRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionOutcome;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IngestionRecorderImplTest {

    private static final String TEAM = "T03";
    private static final String TOPIC = "challenges.results";
    private static final String TIMESTAMP = "2026-09-19T15:20:00Z";

    @Mock
    private IngestedEventRepository ingestedEventRepository;

    @Mock
    private IngestionCounterRepository ingestionCounterRepository;

    @InjectMocks
    private IngestionRecorderImpl ingestionRecorder;

    private static EventEnvelope<JsonNode> envelope(String timestamp, String producer, JsonNode payload) {
        return new EventEnvelope<>("evt-1", "CHALLENGE_COMPLETED", 1, timestamp, producer, payload);
    }

    private static JsonNode payload() {
        return JsonNodeFactory.instance.objectNode().put("courseId", "cur-2026-2w2");
    }

    private IngestedEvent recordProcessedAndCaptureEvent(EventEnvelope<JsonNode> envelope) {
        when(ingestionCounterRepository.existsById(TEAM)).thenReturn(true);
        ingestionRecorder.record(TEAM, TOPIC, envelope, IngestionOutcome.PROCESSED);
        ArgumentCaptor<IngestedEvent> saved = ArgumentCaptor.forClass(IngestedEvent.class);
        verify(ingestedEventRepository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    @DisplayName("Un evento procesado se guarda con los datos del envelope y suma al contador del equipo")
    void record_processed_storesEventAndIncrementsProcessed() {
        // GIVEN
        EventEnvelope<JsonNode> envelope = envelope(TIMESTAMP, "tema-03-desafios", payload());

        // WHEN
        IngestedEvent event = recordProcessedAndCaptureEvent(envelope);

        // THEN
        assertEquals("evt-1", event.getEventId());
        assertEquals(TEAM, event.getSourceTeam());
        assertEquals(TOPIC, event.getTopic());
        assertEquals("CHALLENGE_COMPLETED", event.getEventType());
        assertEquals("tema-03-desafios", event.getProducer());
        assertEquals(OffsetDateTime.parse(TIMESTAMP), event.getOccurredAt());
        assertEquals("{\"courseId\":\"cur-2026-2w2\"}", event.getPayload());
        verify(ingestionCounterRepository).incrementProcessed(TEAM, event.getReceivedAt());
    }

    @Test
    @DisplayName("La primera vez que aparece un equipo se crea su contador en cero")
    void record_firstEventOfTeam_createsEmptyCounter() {
        // GIVEN
        when(ingestionCounterRepository.existsById(TEAM)).thenReturn(false);

        // WHEN
        ingestionRecorder.record(TEAM, TOPIC, null, IngestionOutcome.DEAD_LETTERED);

        // THEN
        ArgumentCaptor<IngestionCounter> created = ArgumentCaptor.forClass(IngestionCounter.class);
        verify(ingestionCounterRepository).saveAndFlush(created.capture());
        assertEquals(TEAM, created.getValue().getSourceTeam());
        assertEquals(0, created.getValue().getEventsProcessed());
    }

    @Test
    @DisplayName("Un equipo que ya tiene contador no se vuelve a crear")
    void record_knownTeam_doesNotCreateCounter() {
        // GIVEN
        when(ingestionCounterRepository.existsById(TEAM)).thenReturn(true);

        // WHEN
        ingestionRecorder.record(TEAM, TOPIC, null, IngestionOutcome.DEAD_LETTERED);

        // THEN
        verify(ingestionCounterRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Un duplicado solo suma a duplicados: no se guarda el evento")
    void record_duplicate_incrementsDuplicatesOnly() {
        // GIVEN
        when(ingestionCounterRepository.existsById(TEAM)).thenReturn(true);

        // WHEN
        ingestionRecorder.record(TEAM, TOPIC, envelope(TIMESTAMP, "tema-03-desafios", payload()),
                IngestionOutcome.DUPLICATE);

        // THEN
        verify(ingestionCounterRepository).incrementDuplicates(TEAM);
        verify(ingestedEventRepository, never()).save(any());
        verify(ingestionCounterRepository, never()).incrementProcessed(anyString(), any());
    }

    @Test
    @DisplayName("Un evento al DLT solo suma a DLT, aunque no haya envelope")
    void record_deadLetteredWithoutEnvelope_incrementsDeadLetteredOnly() {
        // GIVEN
        when(ingestionCounterRepository.existsById(TEAM)).thenReturn(true);

        // WHEN
        ingestionRecorder.record(TEAM, TOPIC, null, IngestionOutcome.DEAD_LETTERED);

        // THEN
        verify(ingestionCounterRepository).incrementDeadLettered(TEAM);
        verify(ingestedEventRepository, never()).save(any());
    }

    @Test
    @DisplayName("Un evento procesado sin envelope es un error de programación")
    void record_processedWithoutEnvelope_throwsIllegalArgument() {
        // GIVEN
        when(ingestionCounterRepository.existsById(TEAM)).thenReturn(true);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class,
                () -> ingestionRecorder.record(TEAM, TOPIC, null, IngestionOutcome.PROCESSED));
        verify(ingestedEventRepository, never()).save(any());
    }

    @Test
    @DisplayName("Sin timestamp del productor se usa el instante de recepción")
    void record_processedWithoutTimestamp_usesReceptionInstant() {
        // WHEN
        IngestedEvent event = recordProcessedAndCaptureEvent(envelope(null, "tema-03-desafios", payload()));

        // THEN
        assertEquals(event.getReceivedAt(), event.getOccurredAt());
    }

    @Test
    @DisplayName("Con un timestamp que no es ISO-8601 se usa el instante de recepción")
    void record_processedWithInvalidTimestamp_usesReceptionInstant() {
        // WHEN
        IngestedEvent event = recordProcessedAndCaptureEvent(envelope("19/09/2026", "tema-03-desafios", payload()));

        // THEN
        assertEquals(event.getReceivedAt(), event.getOccurredAt());
    }

    @Test
    @DisplayName("Un envelope legado sin producer se guarda como productor desconocido y sin payload")
    void record_processedWithoutProducerNorPayload_storesUnknownProducer() {
        // WHEN
        IngestedEvent event = recordProcessedAndCaptureEvent(envelope(TIMESTAMP, null, null));

        // THEN
        assertEquals(IngestionRecorderImpl.UNKNOWN_PRODUCER, event.getProducer());
        assertNull(event.getPayload());
    }
}
