package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.ParameterAuditPayloadDto;

/**
 * Service interface to publish parameter modification audit
 * events towards Tema 01.
 */
public interface ParameterAuditPublisher {

    /**
     * Publishes a ParameterChanged audit event to the
     * identity.audit.events topic in Kafka.
     *
     * @param payload parameter change details
     * @param traceparent distributed trace header value
     * @param requestId HTTP request identifier for correlation
     */
    void publishParameterChangedAudit(ParameterAuditPayloadDto payload, String traceparent, String requestId);
}
