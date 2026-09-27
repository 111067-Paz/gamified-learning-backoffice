package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.reporting.dtos.SourceIngestionStatsDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestionCounterRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionOutcome;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * BDD scenarios of HU10 over the real recorder and report service on H2:
 * freshness is computed at read time, so a stale team becomes fresh again as
 * soon as one of its events is recorded, without any stored flag to clear.
 */
@DataJpaTest
@Tag("integration")
@Import({IngestionRecorderImpl.class, IngestionReportServiceImpl.class,
        IngestionFreshnessScenariosTest.Config.class})
@DisplayName("HU10: detección de datos desactualizados y normalización")
class IngestionFreshnessScenariosTest {

    /** Freshness threshold configured in PAR-23 for these scenarios. */
    private static final int THRESHOLD_MINUTES = 15;

    @TestConfiguration
    static class Config {

        @Bean
        ModelMapper modelMapper() {
            return new ModelMapper();
        }
    }

    @MockitoBean
    private GlobalParameterService globalParameterService;

    @Autowired
    private IngestionRecorderImpl recorder;

    @Autowired
    private IngestionReportServiceImpl reportService;

    @Autowired
    private IngestionCounterRepository ingestionCounterRepository;

    @BeforeEach
    void setUp() {
        when(globalParameterService.findByKey(IngestionReportServiceImpl.FRESHNESS_PARAMETER_KEY))
                .thenReturn(ParameterResponseDto.builder()
                        .key(IngestionReportServiceImpl.FRESHNESS_PARAMETER_KEY)
                        .value(THRESHOLD_MINUTES)
                        .build());
    }

    private void givenLastEventMinutesAgo(String sourceTeam, long minutesAgo) {
        IngestionCounter counter = IngestionCounter.emptyFor(sourceTeam);
        counter.setEventsProcessed(1);
        counter.setLastEventAt(OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(minutesAgo));
        ingestionCounterRepository.saveAndFlush(counter);
    }

    private static EventEnvelope<JsonNode> envelope() {
        return new EventEnvelope<>(UUID.randomUUID(), "CHALLENGE_COMPLETED", 1, Instant.now(),
                "tema-03-challenges", null);
    }

    private SourceIngestionStatsDto statsOf(String sourceTeam) {
        return reportService.findAllSourceStats().stream()
                .filter(stats -> sourceTeam.equals(stats.getSourceTeam()))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("Esc. 1: 16 minutos sin datos de un tema lo marca desactualizado")
    void findAllSourceStats_sixteenMinutesWithoutData_marksTeamStale() {
        // GIVEN
        givenLastEventMinutesAgo("T03", 16);

        // WHEN
        SourceIngestionStatsDto stats = statsOf("T03");

        // THEN
        assertTrue(stats.isStale());
        assertEquals(THRESHOLD_MINUTES, stats.getThresholdMinutes());
    }

    @Test
    @DisplayName("Esc. 2: con todos los temas al día no hay ningún aviso")
    void findAllSourceStats_everyTeamUpToDate_reportsNoStaleTeam() {
        // GIVEN
        givenLastEventMinutesAgo("T02", 1);
        givenLastEventMinutesAgo("T03", 10);
        givenLastEventMinutesAgo("T05", 14);

        // WHEN
        List<SourceIngestionStatsDto> stats = reportService.findAllSourceStats();

        // THEN
        assertEquals(List.of("T02", "T03", "T05"),
                stats.stream().map(SourceIngestionStatsDto::getSourceTeam).toList());
        assertTrue(stats.stream().noneMatch(SourceIngestionStatsDto::isStale));
    }

    @Test
    @DisplayName("Esc. 3: cuando llega un dato del tema desactualizado la marca se retira sola")
    void record_eventArrivesForStaleTeam_clearsStaleOnNextRead() {
        // GIVEN
        givenLastEventMinutesAgo("T03", 40);
        assertTrue(statsOf("T03").isStale());

        // WHEN
        recorder.record("T03", "challenge.events", envelope(), IngestionOutcome.PROCESSED);

        // THEN
        SourceIngestionStatsDto stats = statsOf("T03");
        assertFalse(stats.isStale());
        assertEquals(0L, stats.getMinutesSinceLastEvent());
        assertEquals(2L, stats.getEventsProcessed());
    }

    @Test
    @DisplayName("Esc. 3: un duplicado o un evento al DLT no cuentan como dato fresco")
    void record_duplicateOrDeadLetteredForStaleTeam_keepsTeamStale() {
        // GIVEN
        givenLastEventMinutesAgo("T03", 40);

        // WHEN
        recorder.record("T03", "challenge.events", envelope(), IngestionOutcome.DUPLICATE);
        recorder.record("T03", "challenge.events", null, IngestionOutcome.DEAD_LETTERED);

        // THEN
        assertTrue(statsOf("T03").isStale());
    }
}
