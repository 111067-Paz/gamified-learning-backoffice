package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.ManualAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence of manual alerts (#11865). Row level security limits every
 * query to the course scope the request resolved.
 */
@Repository
public interface ManualAlertRepository extends JpaRepository<ManualAlert, UUID> {

    /**
     * Finds the alert stored with the given idempotency key.
     *
     * @param idempotencyKey client key of the request
     * @return the stored alert, or empty when not found
     */
    Optional<ManualAlert> findByIdempotencyKey(String idempotencyKey);

    /**
     * Lists the alerts of one course, newest first.
     *
     * @param courseId course identifier
     * @return the alerts of the course, never null
     */
    List<ManualAlert> findByCourseIdOrderByCreatedAtDesc(String courseId);

    /**
     * Lists every alert the scope allows, newest first.
     *
     * @return the visible alerts, never null
     */
    List<ManualAlert> findAllByOrderByCreatedAtDesc();

    /**
     * Inserts the alert unless another request already stored its idempotency key.
     *
     * @param alert alert to persist
     * @return 1 if inserted, 0 if the key already existed
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO reporting.manual_alert "
            + "(id, idempotency_key, course_id, title, message, recipients, notices_count, created_by, created_at) "
            + "VALUES (:#{#alert.id}, :#{#alert.idempotencyKey}, :#{#alert.courseId}, :#{#alert.title}, "
            + ":#{#alert.message}, :#{#alert.recipients.name()}, :#{#alert.noticesCount}, "
            + ":#{#alert.createdBy}, :#{#alert.createdAt}) "
            + "ON CONFLICT (idempotency_key) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("alert") ManualAlert alert);
}
