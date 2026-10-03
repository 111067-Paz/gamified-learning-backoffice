package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import ar.edu.utn.frc.tup.p4.reporting.entities.ProjectionCheckpoint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Append-only store of the events accepted from other teams (S7, HU08).
 */
@Repository
public interface IngestedEventRepository extends JpaRepository<IngestedEvent, UUID> {

    /**
     * Latest events of every source team, newest first.
     *
     * @param limit page holding the maximum number of events to return
     * @return the events, empty when none was ingested
     */
    List<IngestedEvent> findAllByOrderByReceivedAtDesc(Pageable limit);

    /**
     * Latest events of one source team, newest first.
     *
     * @param sourceTeam team that published the events
     * @param limit page holding the maximum number of events to return
     * @return the events, empty when the team never published
     */
    List<IngestedEvent> findBySourceTeamOrderByReceivedAtDesc(String sourceTeam, Pageable limit);

    // Keyset over (receivedAt, id) instead of an offset: the projector resumes
    // right after its checkpoint, and the upper bound leaves out the events
    // whose consumer transaction may still be committing. The receivedAt >=
    // bound is redundant with the OR, but it is what lets PostgreSQL start the
    // index scan at the checkpoint instead of filtering every older event.
    /**
     * Events of the given types received after a checkpoint, oldest first.
     * @param eventTypes event types to project
     * @param after checkpoint: last projected receivedAt and row id
     * @param receivedUntil latest receivedAt to include
     * @param limit page holding the maximum number of events to return
     * @return the events, empty when nothing new arrived
     */
    @Query("""
            select e from IngestedEvent e
            where e.eventType in :eventTypes
              and e.receivedAt >= :#{#after.lastReceivedAt}
              and (e.receivedAt > :#{#after.lastReceivedAt}
                   or (e.receivedAt = :#{#after.lastReceivedAt} and e.id > :#{#after.lastEventRowId}))
              and e.receivedAt <= :receivedUntil
            order by e.receivedAt asc, e.id asc
            """)
    List<IngestedEvent> findProjectableAfter(@Param("eventTypes") Collection<String> eventTypes,
            @Param("after") ProjectionCheckpoint after,
            @Param("receivedUntil") OffsetDateTime receivedUntil,
            Pageable limit);
}
