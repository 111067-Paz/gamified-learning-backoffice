package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data repository for {@link Alert} entities (HU14).
 */
@Repository
public interface AlertRepository extends JpaRepository<Alert, UUID> {

    /**
     * Finds alerts filtered by lifecycle status.
     *
     * @param status status filter (ACTIVE, RESOLVED)
     * @return list of alerts
     */
    List<Alert> findByStatus(AlertStatus status);

    /**
     * Finds active alert for a given threshold and course to prevent duplicate alerts.
     *
     * @param thresholdId threshold identifier
     * @param courseId course identifier
     * @param status alert status
     * @return optional active alert
     */
    Optional<Alert> findByThresholdIdAndCourseIdAndStatus(UUID thresholdId, String courseId, AlertStatus status);

    /**
     * Finds all alerts ordered by triggered timestamp descending.
     *
     * @return list of alerts
     */
    List<Alert> findAllByOrderByTriggeredAtDesc();
}
