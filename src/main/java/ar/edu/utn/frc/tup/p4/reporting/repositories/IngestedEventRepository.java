package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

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
}
