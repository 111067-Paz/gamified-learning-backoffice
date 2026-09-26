package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the per-team counter row behind the freshness report (S7, HU08/HU10).
 */
@DataJpaTest
class IngestionCounterRepositoryTest {

    @Autowired
    private IngestionCounterRepository repository;

    @Test
    @DisplayName("Un contador nuevo arranca en cero y sin último evento")
    void saveAndFlush_newCounter_startsAtZeroWithoutLastEvent() {
        // GIVEN
        repository.saveAndFlush(IngestionCounter.emptyFor("T02"));

        // WHEN
        IngestionCounter counter = repository.findById("T02").orElseThrow();

        // THEN
        assertEquals(0, counter.getEventsProcessed());
        assertEquals(0, counter.getDuplicatesDiscarded());
        assertEquals(0, counter.getDeadLettered());
        assertNull(counter.getLastEventAt());
    }

    @Test
    @DisplayName("Los contadores y el último evento se actualizan sobre la misma fila del equipo")
    void saveAndFlush_existingTeam_updatesSameRow() {
        // GIVEN
        repository.saveAndFlush(IngestionCounter.emptyFor("T03"));
        OffsetDateTime lastEventAt = OffsetDateTime.of(2026, 9, 26, 12, 0, 0, 0, ZoneOffset.UTC);
        IngestionCounter counter = repository.findById("T03").orElseThrow();
        counter.setEventsProcessed(5);
        counter.setDuplicatesDiscarded(2);
        counter.setDeadLettered(1);
        counter.setLastEventAt(lastEventAt);

        // WHEN
        repository.saveAndFlush(counter);

        // THEN
        IngestionCounter reloaded = repository.findById("T03").orElseThrow();
        assertEquals(1, repository.count());
        assertEquals(5, reloaded.getEventsProcessed());
        assertEquals(2, reloaded.getDuplicatesDiscarded());
        assertEquals(1, reloaded.getDeadLettered());
        assertTrue(lastEventAt.isEqual(reloaded.getLastEventAt()));
    }

    @Test
    @DisplayName("El reporte de frescura recibe los equipos ordenados por código")
    void findAllByOrderBySourceTeamAsc_severalTeams_returnsSortedByTeam() {
        // GIVEN
        repository.saveAndFlush(IngestionCounter.emptyFor("T03"));
        repository.saveAndFlush(IngestionCounter.emptyFor("T02"));

        // WHEN
        List<IngestionCounter> counters = repository.findAllByOrderBySourceTeamAsc();

        // THEN
        assertEquals(List.of("T02", "T03"), counters.stream().map(IngestionCounter::getSourceTeam).toList());
    }
}
