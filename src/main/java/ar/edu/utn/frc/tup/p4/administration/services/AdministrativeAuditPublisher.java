package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;

/**
 * Publishes administrative actions to the identity.audit stream through the
 * transactional outbox (S2 2.3). Meant for the ADMIN facades over T07 (S4-S6).
 */
public interface AdministrativeAuditPublisher {

    /**
     * Appends the audit event to the outbox, inside the caller transaction.
     *
     * @param event action, target, targetKey and actorId are mandatory
     */
    void publish(AdministrativeAuditEventDto event);
}
