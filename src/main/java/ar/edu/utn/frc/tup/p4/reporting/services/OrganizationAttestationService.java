package ar.edu.utn.frc.tup.p4.reporting.services;

/**
 * Registers the organization the Gateway attested for an authenticated person. The Gateway only lets a
 * person through when Users holds their organization as active, so the header is evidence that Reporting
 * may accept events of that organization even before Users publishes a lifecycle event for it.
 */
public interface OrganizationAttestationService {

    /**
     * Registers the organization as active when it is still unknown. Anything that is not a person with a
     * valid organization UUID is ignored, and data access failures never reach the caller.
     *
     * @param principalType raw value of the {@code X-Principal-Type} header, may be null
     * @param organizationHeader raw value of the {@code X-Organization-Id} header, may be null
     */
    void attest(String principalType, String organizationHeader);
}
