package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.ManualAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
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
public interface ManualAlertRepository extends JpaRepository<ManualAlert, UUID>, JpaSpecificationExecutor<ManualAlert> {

    /**
     * Finds the alert an author stored with the given idempotency key.
     *
     * @param createdBy author of the alert
     * @param idempotencyKey client key of the request
     * @return the stored alert, or empty when not found or outside the scope
     */
    Optional<ManualAlert> findByCreatedByAndIdempotencyKey(String createdBy, String idempotencyKey);

    /**
     * Lists the alerts of one course of an organization, newest first.
     *
     * @param organizationId organization that owns the alerts
     * @param courseId course identifier
     * @return the alerts of the course, never null
     */
    List<ManualAlert> findByOrganizationIdAndCourseIdOrderByCreatedAtDesc(UUID organizationId, String courseId);

    /**
     * Lists every alert of an organization the scope allows, newest first.
     *
     * @param organizationId organization that owns the alerts
     * @return the visible alerts, never null
     */
    List<ManualAlert> findAllByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    /**
     * Counts the alerts of an organization.
     *
     * @param organizationId organization that owns the alerts
     * @return number of manual alerts of the organization
     */
    long countByOrganizationId(UUID organizationId);

    /**
     * Inserts the alert unless its author already stored the same idempotency key.
     *
     * @param alert alert to persist
     * @return 1 if inserted, 0 if the key already existed
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO reporting.manual_alert "
            + "(id, idempotency_key, organization_id, course_id, title, message, recipients, notices_count, "
            + "created_by, created_at, request_hash) "
            + "VALUES (:#{#alert.id}, :#{#alert.idempotencyKey}, :#{#alert.organizationId}, :#{#alert.courseId}, "
            + ":#{#alert.title}, "
            + ":#{#alert.message}, :#{#alert.recipients.name()}, :#{#alert.noticesCount}, "
            + ":#{#alert.createdBy}, :#{#alert.createdAt}, :#{#alert.requestHash}) "
            + "ON CONFLICT (created_by, idempotency_key) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("alert") ManualAlert alert);
}
