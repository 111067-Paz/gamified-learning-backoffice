package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Running ingestion totals, one row per source team (S7, HU08/HU10).
 *
 * <p>The increments run as a single UPDATE in the database, so two events of
 * the same team handled at once cannot overwrite each other's count.</p>
 */
@Repository
public interface IngestionCounterRepository extends JpaRepository<IngestionCounter, String> {

    /**
     * Every source team counter in a stable order for the freshness report.
     *
     * @return the counters, empty when no team was recorded yet
     */
    List<IngestionCounter> findAllByOrderBySourceTeamAsc();

    /**
     * Counts one accepted event and moves the last event instant.
     *
     * @param sourceTeam team that published the event
     * @param receivedAt instant the event was accepted
     * @return rows updated, 0 when the team has no counter yet
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE IngestionCounter c SET c.eventsProcessed = c.eventsProcessed + 1, "
            + "c.lastEventAt = :receivedAt WHERE c.sourceTeam = :sourceTeam")
    int incrementProcessed(@Param("sourceTeam") String sourceTeam,
                           @Param("receivedAt") OffsetDateTime receivedAt);

    /**
     * Counts one redelivery discarded by the deduplication.
     *
     * @param sourceTeam team that published the event
     * @return rows updated, 0 when the team has no counter yet
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE IngestionCounter c SET c.duplicatesDiscarded = c.duplicatesDiscarded + 1 "
            + "WHERE c.sourceTeam = :sourceTeam")
    int incrementDuplicates(@Param("sourceTeam") String sourceTeam);

    /**
     * Counts one malformed event sent to the Dead Letter Topic.
     *
     * @param sourceTeam team that published the event
     * @return rows updated, 0 when the team has no counter yet
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE IngestionCounter c SET c.deadLettered = c.deadLettered + 1 "
            + "WHERE c.sourceTeam = :sourceTeam")
    int incrementDeadLettered(@Param("sourceTeam") String sourceTeam);

    /**
     * Atomically counts one accepted event and updates the last event instant,
     * creating the row if it does not exist yet.
     *
     * @param sourceTeam team that published the event
     * @param receivedAt instant the event was accepted
     * @return rows affected
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO reporting.ingestion_counter "
            + "(source_team, events_processed, duplicates_discarded, dead_lettered, last_event_at) "
            + "VALUES (:sourceTeam, 1, 0, 0, :receivedAt) "
            + "ON CONFLICT (source_team) DO UPDATE SET "
            + "events_processed = reporting.ingestion_counter.events_processed + 1, "
            + "last_event_at = EXCLUDED.last_event_at", nativeQuery = true)
    int upsertProcessed(@Param("sourceTeam") String sourceTeam,
                        @Param("receivedAt") OffsetDateTime receivedAt);

    /**
     * Atomically counts one redelivery discarded by the deduplication,
     * creating the row if it does not exist yet.
     *
     * @param sourceTeam team that published the event
     * @return rows affected
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO reporting.ingestion_counter "
            + "(source_team, events_processed, duplicates_discarded, dead_lettered, last_event_at) "
            + "VALUES (:sourceTeam, 0, 1, 0, NULL) "
            + "ON CONFLICT (source_team) DO UPDATE SET "
            + "duplicates_discarded = reporting.ingestion_counter.duplicates_discarded + 1", nativeQuery = true)
    int upsertDuplicates(@Param("sourceTeam") String sourceTeam);

    /**
     * Atomically counts one malformed event sent to the Dead Letter Topic,
     * creating the row if it does not exist yet.
     *
     * @param sourceTeam team that published the event
     * @return rows affected
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO reporting.ingestion_counter "
            + "(source_team, events_processed, duplicates_discarded, dead_lettered, last_event_at) "
            + "VALUES (:sourceTeam, 0, 0, 1, NULL) "
            + "ON CONFLICT (source_team) DO UPDATE SET "
            + "dead_lettered = reporting.ingestion_counter.dead_lettered + 1", nativeQuery = true)
    int upsertDeadLettered(@Param("sourceTeam") String sourceTeam);
}
