package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;

/**
 * Generic writer of domain events into the Transactional Outbox (S3, frozen
 * contract). Consumers: S5 (MODEL_PROVIDER_CHANGED) and S6
 * (LLM_MODEL_DRIFT_DETECTED).
 */
public interface DomainEventOutbox {

    /**
     * Appends an event to the outbox inside the transaction of the caller, so
     * the business change and its event are saved together or not at all. It
     * fails if there is no transaction.
     * @param event the event to store; aggregate, partition key and event type
     *   are mandatory
     */
    void append(OutboxEventRequestDto event);
}
