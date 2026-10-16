package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.NoticeDispatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence of manual notices (S3-31).
 */
public interface NoticeDispatchRepository extends JpaRepository<NoticeDispatch, UUID> {

    /**
     * Finds the notice stored with the given idempotency key.
     *
     * @param idempotencyKey client key of the request
     * @return the stored notice, or empty when not found
     */
    Optional<NoticeDispatch> findByIdempotencyKey(String idempotencyKey);
}
