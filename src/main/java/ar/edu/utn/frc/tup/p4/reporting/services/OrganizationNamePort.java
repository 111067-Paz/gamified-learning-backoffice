package ar.edu.utn.frc.tup.p4.reporting.services;

import java.util.Optional;
import java.util.UUID;

/**
 * Port to the name of an organization, which users-service (T01) owns. The
 * reports show it in their header; without it they simply carry no name.
 */
public interface OrganizationNamePort {

    /**
     * Looks up the name an organization shows to its users. It never fails:
     * when the service is off or does not answer, the name is just unknown.
     *
     * @param organizationId organization identifier
     * @return the display name, or the name when there is none; else empty
     */
    Optional<String> displayName(UUID organizationId);
}
