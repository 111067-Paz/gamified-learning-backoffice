package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.AuditEntry;
import ar.edu.utn.frc.tup.p4.administration.services.AuditExportReadService;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Builds audit export rows in the endpoint's database order. */
@Component
@RequiredArgsConstructor
public class ParameterAuditRows {

    /** Readable columns of the parameters audit export. */
    static final List<String> HEADERS = List.of("Evento", "Entidad", "Clave", "Nombre",
            "Antes", "Despues", "Motivo", "Modificado por", "Fecha");

    /** Label of an author with no name to show; it claims no role. */
    private static final String AUTHOR_FALLBACK = "Usuario sin nombre";

    /** Markers the platform writes as author of its own changes, e.g. SYSTEM_ALIGN. */
    private static final Pattern SYSTEM_MARKER = Pattern.compile("SYSTEM_[A-Z0-9_]+");

    /** Maximum number of audit entries accepted by one export. */
    static final int MAX_AUDIT_ROWS = 20_000;

    /** Administration-owned read port using the endpoint specification. */
    private final AuditExportReadService auditReadService;

    /** Tells how the users who changed a parameter are called. */
    private final ExportNameResolver nameResolver;

    /** Time zone of the report engine. */
    private final ReportEngineProperties engineProperties;

    /** Serializes the JSON values of the parameters. */
    private final ObjectMapper objectMapper;

    /** Builds rows using the default endpoint order.
     * @param filter optional normalized filters
     * @param organizationId owning organization
     * @return matching rows
     */
    public List<List<String>> build(final AuditHistoryFilter filter, final UUID organizationId) {
        return build(filter, null, organizationId);
    }

    /** Builds rows in the same order as GET /audit.
     * @param filter optional normalized filters
     * @param sort public sort expression
     * @param organizationId owning organization
     * @return matching rows without identifier leakage
     */
    public List<List<String>> build(final AuditHistoryFilter filter, final String sort, final UUID organizationId) {
        Objects.requireNonNull(organizationId, "An audit export needs the organization of the job");
        final AuditHistoryFilter effective = filter == null ? AuditHistoryFilter.NONE : filter;
        final List<AuditEntry> entries = auditReadService.findEntries(effective, sort, organizationId, MAX_AUDIT_ROWS);
        final Map<String, String> names = lookUpAuthorNames(entries, organizationId);
        return entries.stream().map(entry -> buildRow(entry, names)).toList();
    }

    /** Checks existence with the same predicates, without loading rows.
     * @param filter optional normalized filters
     * @param organizationId owning organization
     * @return whether any audit entry matches
     */
    public boolean hasRows(final AuditHistoryFilter filter, final UUID organizationId) {
        Objects.requireNonNull(organizationId, "An audit export needs the organization of the job");
        return auditReadService.hasEntries(filter == null ? AuditHistoryFilter.NONE : filter, organizationId);
    }

    /** Checks whether matching rows exceed the export cap without loading entries.
     * @param filter optional normalized filters
     * @param organizationId owning organization
     * @return true when matching entries exceed {@link #MAX_AUDIT_ROWS}
     */
    public boolean exceedsLimit(final AuditHistoryFilter filter, final UUID organizationId) {
        Objects.requireNonNull(organizationId, "An audit export needs the organization of the job");
        return auditReadService.exceedsLimit(
                filter == null ? AuditHistoryFilter.NONE : filter, organizationId, MAX_AUDIT_ROWS);
    }

    /** Formats one immutable historical snapshot.
     * @param entry stored audit entry
     * @param names directory names for missing historical actors
     * @return cells in header order
     */
    private List<String> buildRow(final AuditEntry entry, final Map<String, String> names) {
        final String date = entry.getOccurredAt() == null ? "" : ExportCells.formatDateTime(
                entry.getOccurredAt().atOffset(ZoneOffset.UTC), engineProperties.getZoneId());
        return List.of(ExportCells.redactIdentifiers(entry.getEventType()),
                ExportCells.redactIdentifiers(entry.getEntityType()),
                ExportCells.redactIdentifiers(entry.getEntityKey()),
                ExportCells.redactIdentifiers(entry.getEntityLabel()),
                ExportCells.redactIdentifiers(serializeValue(entry.getOldValue())),
                ExportCells.redactIdentifiers(serializeValue(entry.getNewValue())),
                ExportCells.redactIdentifiers(entry.getReason()), authorLabel(entry, names), date);
    }

    /** Resolves only missing historical names, in one directory call.
     * @param entries ordered audit entries
     * @param organizationId owning organization
     * @return available directory names
     */
    private Map<String, String> lookUpAuthorNames(final List<AuditEntry> entries, final UUID organizationId) {
        final Set<String> authorIds = new LinkedHashSet<>();
        for (AuditEntry entry : entries) {
            if (!ExportCells.isUsableName(entry.getActorName()) && ExportCells.isIdentifier(entry.getActorId())) {
                authorIds.add(entry.getActorId());
            }
        }
        if (authorIds.isEmpty()) {
            return Map.of();
        }
        final Map<String, String> names = nameResolver.studentNames(authorIds, organizationId);
        return names == null ? Map.of() : names;
    }

    /** Prefers historical names, then directory names, then a neutral label.
     * @param entry stored actor snapshot
     * @param names resolved directory names
     * @return safe actor label, never a UUID
     */
    private static String authorLabel(final AuditEntry entry, final Map<String, String> names) {
        if (ExportCells.isUsableName(entry.getActorName())) {
            return entry.getActorName();
        }
        final String actorId = entry.getActorId();
        if (actorId != null && SYSTEM_MARKER.matcher(actorId).matches()) {
            return actorId;
        }
        final String name = actorId == null ? null : names.get(actorId);
        return ExportCells.isUsableName(name) ? name : AUTHOR_FALLBACK;
    }

    /** Serializes a snapshot without changing plain string values.
     * @param value stored JSON snapshot
     * @return readable JSON or an empty cell
     */
    private String serializeValue(final Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String stringValue) {
            return stringValue;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
    }
}
