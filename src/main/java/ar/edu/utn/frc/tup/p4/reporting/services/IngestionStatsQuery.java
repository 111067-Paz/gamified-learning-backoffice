package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.SourceIngestionStatsDto;

import java.util.List;

/**
 * Read port over the ingestion statistics and freshness (implemented by S7,
 * frozen contract). Consumer: S8, to show the read contracts with their live
 * state.
 */
public interface IngestionStatsQuery {

    /**
     * Lists the statistics of every source theme that has ingestion data.
     * @return one entry per source theme, or an empty list when nothing was
     *   ingested yet
     */
    List<SourceIngestionStatsDto> findAllSourceStats();

    /**
     * Freshness threshold applied to the statistics.
     * @return PAR-23 in minutes, or 15 when it is missing or invalid
     */
    int freshnessThresholdMinutes();
}
