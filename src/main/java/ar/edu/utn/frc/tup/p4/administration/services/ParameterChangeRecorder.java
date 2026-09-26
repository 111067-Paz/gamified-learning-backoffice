package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;

/**
 * Records, inside the transaction that changes a global parameter, the event that
 * announces the change to the other services (Transactional Outbox, US-01 T4).
 * The row is later forwarded to Kafka by the outbox publisher.
 */
public interface ParameterChangeRecorder {

    /**
     * Writes the configuration-changed event of a parameter into the outbox.
     * It must be called within the transaction that persisted the change, so that
     * the change and its event are saved together or not at all.
     *
     * @param savedParameter the parameter already persisted with its new value and version
     * @param previousVersion the version before the change, or null when there was none
     */
    void record(GlobalParameter savedParameter, Integer previousVersion);
}
