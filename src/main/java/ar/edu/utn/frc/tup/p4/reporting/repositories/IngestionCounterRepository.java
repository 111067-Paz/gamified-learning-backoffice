package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Running ingestion totals, one row per source team (S7, HU08/HU10).
 */
@Repository
public interface IngestionCounterRepository extends JpaRepository<IngestionCounter, String> {

    /**
     * Every source team counter in a stable order for the freshness report.
     *
     * @return the counters, empty when no team was recorded yet
     */
    List<IngestionCounter> findAllByOrderBySourceTeamAsc();
}
