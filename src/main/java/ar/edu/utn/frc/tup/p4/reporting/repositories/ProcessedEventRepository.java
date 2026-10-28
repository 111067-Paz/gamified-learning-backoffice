package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.ProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Deduplication store shared by the Kafka consumers (US-08 T1).
 */
@Repository
public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, UUID> {

    /**
     * Tells whether the consumer already processed the event.
     *
     * @param consumer logical name of the consumer
     * @param eventId eventId carried by the envelope
     * @return true when the event was already applied by that consumer
     */
    boolean existsByConsumerAndEventId(String consumer, String eventId);

    /**
     * Tells whether this organization already processed the event.
     *
     * @param organizationId organization identifier
     * @param consumer logical consumer name
     * @param eventId event identifier
     * @return true when the event was already applied within the organization
     */
    boolean existsByOrganizationIdAndConsumerAndEventId(UUID organizationId, String consumer, String eventId);

    /**
     * Tells whether the consumer already processed a platform event, one
     * that has no organization.
     *
     * @param consumer logical consumer name
     * @param eventId event identifier
     * @return true when the platform event was already applied by that consumer
     */
    boolean existsByOrganizationIdIsNullAndConsumerAndEventId(String consumer, String eventId);

    /**
     * Last version the consumer applied for a key, used to discard stale events.
     *
     * @param consumer logical name of the consumer
     * @param aggregateKey key the version ordering applies to
     * @return the highest version applied, empty when the key is new
     */
    @Query("SELECT MAX(p.eventVersion) FROM ProcessedEvent p "
            + "WHERE p.consumer = :consumer AND p.aggregateKey = :aggregateKey")
    Optional<Integer> findLastVersion(@Param("consumer") String consumer,
                                      @Param("aggregateKey") String aggregateKey);
}
