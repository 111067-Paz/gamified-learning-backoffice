package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.entities.AuditEntry;

import java.util.List;
import java.util.UUID;

/** Read port for bounded exports of the organization's append-only audit. */
public interface AuditExportReadService {

    /** Reads the same filtered order as the administrative audit endpoint.
     * @param filter normalized filters
     * @param sort public sort expression
     * @param organizationId owning organization
     * @param maxRows maximum accepted result size
     * @return matching entries, never silently truncated
     */
    List<AuditEntry> findEntries(AuditHistoryFilter filter, String sort, UUID organizationId, int maxRows);

    /** Checks for any matching entry without loading the result.
     * @param filter normalized filters
     * @param organizationId owning organization
     * @return whether any entry matches
     */
    boolean hasEntries(AuditHistoryFilter filter, UUID organizationId);
}
