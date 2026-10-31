package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.repositories.OrganizationStatusRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.OrganizationAttestationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registers the organizations the Gateway attests for people, remembering the ones already stored so
 * a request does not hit the database again. The cache only holds organizations whose insert succeeded.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OrganizationAttestationServiceImpl implements OrganizationAttestationService {

    /** Principal type the Gateway sends for a person (the filter keeps its own private copy). */
    private static final String PRINCIPAL_TYPE_USER = "user";

    /** Durable organization status snapshot written when an organization is attested. */
    private final OrganizationStatusRepository organizationStatusRepository;

    /** Organizations already stored by this instance. */
    private final Set<UUID> attested = ConcurrentHashMap.newKeySet();

    /**
     * {@inheritDoc}
     */
    @Override
    public void attest(String principalType, String organizationHeader) {
        if (principalType == null || !PRINCIPAL_TYPE_USER.equals(principalType.trim().toLowerCase(Locale.ROOT))
                || organizationHeader == null || organizationHeader.isBlank()) {
            return;
        }
        UUID organizationId;
        try {
            organizationId = UUID.fromString(organizationHeader.trim());
        } catch (IllegalArgumentException invalidUuid) {
            return;
        }
        if (attested.contains(organizationId)) {
            return;
        }
        try {
            organizationStatusRepository.registerIfAbsent(organizationId);
            attested.add(organizationId);
        } catch (DataAccessException failure) {
            log.warn("Could not register attested organization {} ({})", organizationId,
                    failure.getClass().getSimpleName());
        }
    }
}
