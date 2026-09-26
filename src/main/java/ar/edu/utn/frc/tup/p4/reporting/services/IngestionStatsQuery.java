package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.SourceIngestionStatsDto;

import java.util.List;

/**
 * Per-team ingestion counters with their freshness (S7, HU08/HU10).
 * S7 implements it; S8 consumes it for the read contracts registry.
 */
public interface IngestionStatsQuery {

    /**
     * Counters and freshness of every source team that ever showed up, sorted
     * by team. Freshness is computed at read time: {@code stale} when the last
     * event is older than PAR-23 minutes (15 when PAR-23 is not configured).
     *
     * @return one entry per source team, empty when no event was ever recorded
     */
    List<SourceIngestionStatsDto> findAllSourceStats();
}
