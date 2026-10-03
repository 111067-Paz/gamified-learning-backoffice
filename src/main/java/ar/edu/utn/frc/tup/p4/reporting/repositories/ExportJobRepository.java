package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ExportJob} entities.
 */
@Repository
public interface ExportJobRepository extends JpaRepository<ExportJob, UUID> {

    /**
     * Finds all export jobs requested by a specific user ordered by creation timestamp descending.
     *
     * @param requesterId the user identifier
     * @return list of matching export jobs
     */
    List<ExportJob> findByRequesterIdOrderByCreatedAtDesc(String requesterId);

    /**
     * Finds export jobs by status whose expiration timestamp is before the given cutoff.
     *
     * @param status the status to search for
     * @param cutoff the expiration cutoff instant
     * @return list of expired jobs
     */
    List<ExportJob> findByStatusAndExpiresAtBefore(ExportStatus status, OffsetDateTime cutoff);
}
