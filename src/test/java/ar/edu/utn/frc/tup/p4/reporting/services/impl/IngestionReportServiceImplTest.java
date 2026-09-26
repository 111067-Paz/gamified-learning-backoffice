package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestedEventDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.SourceIngestionStatsDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestionCounterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.PageRequest;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IngestionReportServiceImplTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 9, 26, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final int THRESHOLD = 15;

    @Mock
    private IngestionCounterRepository ingestionCounterRepository;

    @Mock
    private IngestedEventRepository ingestedEventRepository;

    @Mock
    private GlobalParameterService globalParameterService;

    private IngestionReportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new IngestionReportServiceImpl(
                ingestionCounterRepository, ingestedEventRepository, globalParameterService, new ModelMapper());
    }

    private static IngestionCounter counter(String team, OffsetDateTime lastEventAt) {
        IngestionCounter counter = IngestionCounter.emptyFor(team);
        counter.setEventsProcessed(10);
        counter.setDuplicatesDiscarded(2);
        counter.setDeadLettered(1);
        counter.setLastEventAt(lastEventAt);
        return counter;
    }

    private void givenPar23(Object value) {
        when(globalParameterService.findByKey(IngestionReportServiceImpl.FRESHNESS_PARAMETER_KEY))
                .thenReturn(ParameterResponseDto.builder().key("PAR-23").value(value).version(1).build());
    }

    @Test
    @DisplayName("Borde: 15 minutos exactos con umbral 15 sigue al día")
    void toStats_exactlyThresholdMinutes_isFresh() {
        // WHEN
        SourceIngestionStatsDto stats = IngestionReportServiceImpl.toStats(
                counter("T03", NOW.minusMinutes(15)), THRESHOLD, NOW);

        // THEN
        assertFalse(stats.isStale());
        assertEquals(15L, stats.getMinutesSinceLastEvent());
        assertEquals(THRESHOLD, stats.getThresholdMinutes());
    }

    @Test
    @DisplayName("Borde: 16 minutos con umbral 15 está desactualizado")
    void toStats_oneMinuteOverThreshold_isStale() {
        // WHEN
        SourceIngestionStatsDto stats = IngestionReportServiceImpl.toStats(
                counter("T03", NOW.minusMinutes(16)), THRESHOLD, NOW);

        // THEN
        assertTrue(stats.isStale());
        assertEquals(16L, stats.getMinutesSinceLastEvent());
    }

    @Test
    @DisplayName("Un tema que nunca publicó está desactualizado y sin minutos")
    void toStats_neverPublished_isStaleWithoutMinutes() {
        // WHEN
        SourceIngestionStatsDto stats = IngestionReportServiceImpl.toStats(counter("T02", null), THRESHOLD, NOW);

        // THEN
        assertTrue(stats.isStale());
        assertNull(stats.getMinutesSinceLastEvent());
        assertNull(stats.getLastEventAt());
    }

    @Test
    @DisplayName("Un último evento en el futuro (relojes desfasados) cuenta como 0 minutos")
    void toStats_lastEventInTheFuture_countsAsZeroMinutes() {
        // WHEN
        SourceIngestionStatsDto stats = IngestionReportServiceImpl.toStats(
                counter("T03", NOW.plusMinutes(2)), THRESHOLD, NOW);

        // THEN
        assertFalse(stats.isStale());
        assertEquals(0L, stats.getMinutesSinceLastEvent());
    }

    @Test
    @DisplayName("Los contadores del tema pasan tal cual al reporte")
    void toStats_counters_areCopied() {
        // WHEN
        SourceIngestionStatsDto stats = IngestionReportServiceImpl.toStats(
                counter("T03", NOW.minusMinutes(1)), THRESHOLD, NOW);

        // THEN
        assertEquals("T03", stats.getSourceTeam());
        assertEquals(NOW.minusMinutes(1), stats.getLastEventAt());
        assertEquals(10, stats.getEventsProcessed());
        assertEquals(2, stats.getDuplicatesDiscarded());
        assertEquals(1, stats.getDeadLettered());
    }

    @Test
    @DisplayName("El umbral sale de PAR-23 cuando está configurado")
    void findAllSourceStats_par23Configured_usesItsValue() {
        // GIVEN
        givenPar23(30);
        when(ingestionCounterRepository.findAllByOrderBySourceTeamAsc())
                .thenReturn(List.of(counter("T02", null), counter("T03", null)));

        // WHEN
        List<SourceIngestionStatsDto> stats = service.findAllSourceStats();

        // THEN
        assertEquals(List.of("T02", "T03"), stats.stream().map(SourceIngestionStatsDto::getSourceTeam).toList());
        assertEquals(30, stats.get(0).getThresholdMinutes());
    }

    @Test
    @DisplayName("Sin PAR-23 en el registro el umbral es 15")
    void freshnessThresholdMinutes_par23Missing_returnsDefault() {
        // GIVEN
        when(globalParameterService.findByKey(anyString())).thenThrow(new ParameterNotFoundException("PAR-23"));

        // WHEN / THEN
        assertEquals(IngestionReportServiceImpl.DEFAULT_THRESHOLD_MINUTES, service.freshnessThresholdMinutes());
    }

    @Test
    @DisplayName("Un PAR-23 que no es número usa 15")
    void freshnessThresholdMinutes_par23NotANumber_returnsDefault() {
        // GIVEN
        givenPar23("quince");

        // WHEN / THEN
        assertEquals(IngestionReportServiceImpl.DEFAULT_THRESHOLD_MINUTES, service.freshnessThresholdMinutes());
    }

    @Test
    @DisplayName("Un PAR-23 en cero usa 15")
    void freshnessThresholdMinutes_par23Zero_returnsDefault() {
        // GIVEN
        givenPar23(0);

        // WHEN / THEN
        assertEquals(IngestionReportServiceImpl.DEFAULT_THRESHOLD_MINUTES, service.freshnessThresholdMinutes());
    }

    @Test
    @DisplayName("Sin tema se piden los últimos eventos de todos con el límite pedido")
    void findLatestEvents_withoutSourceTeam_queriesEveryTeam() {
        // GIVEN
        when(ingestedEventRepository.findAllByOrderByReceivedAtDesc(PageRequest.of(0, 50))).thenReturn(List.of());

        // WHEN
        List<IngestedEventDto> events = service.findLatestEvents(" ", 50);

        // THEN
        assertTrue(events.isEmpty());
        verify(ingestedEventRepository, never()).findBySourceTeamOrderByReceivedAtDesc(anyString(), any());
    }

    @Test
    @DisplayName("Con tema se filtra por ese tema, sin espacios")
    void findLatestEvents_withSourceTeam_filtersByTrimmedTeam() {
        // GIVEN
        when(ingestedEventRepository.findBySourceTeamOrderByReceivedAtDesc("T03", PageRequest.of(0, 10)))
                .thenReturn(List.of());

        // WHEN
        service.findLatestEvents(" T03 ", 10);

        // THEN
        verify(ingestedEventRepository).findBySourceTeamOrderByReceivedAtDesc("T03", PageRequest.of(0, 10));
    }

    @Test
    @DisplayName("Un límite fuera de 1..200 se rechaza sin consultar")
    void findLatestEvents_limitOutOfRange_throwsIllegalArgument() {
        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> service.findLatestEvents(null, 0));
        assertThrows(IllegalArgumentException.class,
                () -> service.findLatestEvents(null, IngestionReportServiceImpl.MAX_EVENTS_LIMIT + 1));
        verifyNoInteractions(ingestedEventRepository);
    }

    @Test
    @DisplayName("El mapeo de evento a DTO copia cada campo")
    void findLatestEvents_mapsEveryField() {
        // GIVEN
        IngestedEvent event = new IngestedEvent();
        event.setEventId("evt-1");
        event.setSourceTeam("T03");
        event.setTopic("challenges.results");
        event.setEventType("CHALLENGE_COMPLETED");
        event.setProducer("tema-03-desafios");
        event.setOccurredAt(NOW.minusSeconds(5));
        event.setReceivedAt(NOW);
        event.setPayload("{\"courseId\":\"cur-1\"}");
        when(ingestedEventRepository.findAllByOrderByReceivedAtDesc(PageRequest.of(0, 50)))
                .thenReturn(List.of(event));

        // WHEN
        IngestedEventDto dto = service.findLatestEvents(null, 50).get(0);

        // THEN
        assertEquals("evt-1", dto.getEventId());
        assertEquals("T03", dto.getSourceTeam());
        assertEquals("challenges.results", dto.getTopic());
        assertEquals("CHALLENGE_COMPLETED", dto.getEventType());
        assertEquals("tema-03-desafios", dto.getProducer());
        assertEquals(NOW.minusSeconds(5), dto.getOccurredAt());
        assertEquals(NOW, dto.getReceivedAt());
    }
}
