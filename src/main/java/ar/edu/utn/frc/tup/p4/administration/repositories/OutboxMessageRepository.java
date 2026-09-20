package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Access to the Transactional Outbox rows of the administration context.
 */
@Repository
public interface OutboxMessageRepository extends JpaRepository<OutboxMessage, UUID> {

    /**
     * Finds rows by state, from the oldest to the newest one.
     *
     * @param status the publication state to look for.
     * @param pageable the maximum batch size to return.
     * @return the matching rows, ordered by creation instant.
     */
    List<OutboxMessage> findByStatusOrderByCreatedAtAsc(OutboxStatus status, Pageable pageable);

    /**
     * Finds rows ready to be published (backoff elapsed).
     * @param status the publication state.
     * @param now the current instant for the backoff window.
     * @param pageable the maximum batch size.
     * @return matching rows ordered by creation instant.
     */
    @Query("SELECT m FROM OutboxMessage m "
            + "WHERE m.status = :status AND (m.nextAttemptAt IS NULL OR m.nextAttemptAt <= :now) "
            + "ORDER BY m.createdAt ASC")
    List<OutboxMessage> findReadyToPublish(
            @Param("status") OutboxStatus status,
            @Param("now") OffsetDateTime now,
            Pageable pageable);
}
