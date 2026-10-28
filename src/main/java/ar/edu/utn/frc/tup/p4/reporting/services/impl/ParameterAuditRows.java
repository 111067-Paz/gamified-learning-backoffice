package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditHistorySpecifications;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Builds the rows of the PARAMETERS_AUDIT export from the parameter history.
 * Authors are resolved by name in one call; dates go from UTC to the engine zone.
 * Authors are looked up through the student-name port. Until an
 * {@code ExportNameResolver} adapter for staff/admin users exists (only
 * {@code NoOpExportNameResolver} is wired), every human author shows as
 * "Usuario sin nombre". UUIDs in reason and value are replaced by "[id]".
 */
@Component
@RequiredArgsConstructor
public class ParameterAuditRows {

    /** Readable columns of the parameters audit export. */
    static final List<String> HEADERS = List.of("Clave", "Versión", "Valor", "Motivo",
            "Modificado por", "Fecha");

    /** Label of an author with no name to show; it claims no role. */
    private static final String AUTHOR_FALLBACK = "Usuario sin nombre";

    /** Markers the platform writes as author of its own changes, e.g. SYSTEM_ALIGN. */
    private static final Pattern SYSTEM_MARKER = Pattern.compile("SYSTEM_[A-Z0-9_]+");

    /** The order of the whole history, kept when filters apply: newest first. */
    private static final Sort NEWEST_FIRST = Sort.by(
            Sort.Order.desc("updatedAt"), Sort.Order.asc("paramKey"), Sort.Order.desc("version"));

    /** History of every version of the global parameters: the legacy history of TUP. */
    private final GlobalParameterHistoryRepository parameterHistoryRepository;

    /** History of the overrides of each organization. */
    private final OrganizationParameterHistoryRepository organizationHistoryRepository;

    /** Tells how the users who changed a parameter are called. */
    private final ExportNameResolver nameResolver;

    /** Time zone of the report engine. */
    private final ReportEngineProperties engineProperties;

    /** Serializes the JSON values of the parameters. */
    private final ObjectMapper objectMapper;

    /**
     * Builds the rows of TUP, the organization the shared history belongs to,
     * newest first.
     *
     * @return the audit rows; empty when there is no history
     */
    public List<List<String>> build() {
        return build(AuditHistoryFilter.NONE, OrganizationContext.TUP_ORGANIZATION_ID);
    }

    /**
     * Builds one row per history version of an organization that matches the
     * filters, newest first. They are the rows GET /audit shows to that
     * organization: its own overrides and, only for TUP, the shared history
     * that predates the organizations.
     *
     * @param filter filters of the export; null or none reads the whole history
     * @param organizationId organization of the job
     * @return the audit rows; empty when nothing matches
     */
    public List<List<String>> build(final AuditHistoryFilter filter, final UUID organizationId) {
        final AuditHistoryFilter effective = filter == null ? AuditHistoryFilter.NONE : filter;
        if (!effective.canMatch()) {
            // The history holds only changes and creations.
            return List.of();
        }
        final List<GlobalParameterHistory> histories = new ArrayList<>();
        if (organizationId != null && effective.asksForChanges()) {
            organizationHistoryRepository.findAll(
                    AuditHistorySpecifications.ofOrganization(effective, organizationId), NEWEST_FIRST)
                    .forEach(row -> histories.add(asHistory(row)));
        }
        if (OrganizationContext.TUP_ORGANIZATION_ID.equals(organizationId)) {
            histories.addAll(readLegacyHistory(effective));
        }
        histories.sort(Comparator
                .comparing(GlobalParameterHistory::getUpdatedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                .reversed()
                .thenComparing(GlobalParameterHistory::getParamKey)
                .thenComparing(Comparator.comparing(GlobalParameterHistory::getVersion).reversed()));
        final Map<String, String> authorNames = lookUpAuthorNames(histories);
        final List<List<String>> rows = new ArrayList<>(histories.size());
        for (GlobalParameterHistory h : histories) {
            rows.add(buildRow(h, authorNames));
        }
        return rows;
    }

    private List<GlobalParameterHistory> readLegacyHistory(final AuditHistoryFilter filter) {
        if (AuditHistoryFilter.NONE.equals(filter)) {
            return parameterHistoryRepository.findAllByOrderByUpdatedAtDescParamKeyAscVersionDesc();
        }
        return parameterHistoryRepository.findAll(AuditHistorySpecifications.of(filter), NEWEST_FIRST);
    }

    private static GlobalParameterHistory asHistory(final OrganizationParameterHistory row) {
        return GlobalParameterHistory.builder()
                .id(row.getId())
                .paramKey(row.getParamKey())
                .value(row.getValue())
                .version(row.getVersion())
                .reason(row.getReason())
                .updatedBy(row.getUpdatedBy())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    private List<String> buildRow(final GlobalParameterHistory h, final Map<String, String> authorNames) {
        // updated_at is stored in UTC, the zone GET /audit reads it in.
        final String date = h.getUpdatedAt() != null
                ? ExportCells.formatDateTime(h.getUpdatedAt().atOffset(ZoneOffset.UTC), engineProperties.getZoneId())
                : "";
        return List.of(
                Objects.toString(h.getParamKey(), ""),
                Objects.toString(h.getVersion(), ""),
                ExportCells.redactIdentifiers(serializeValue(h.getValue())),
                ExportCells.redactIdentifiers(h.getReason()),
                authorLabel(h.getUpdatedBy(), authorNames),
                date
        );
    }

    // Pending: authors are staff, not students; they need their own name port.
    // updated_by holds the X-User-Id UUID of the author, or a system marker
    // such as SYSTEM_ALIGN; only the UUIDs are looked up, all in one call.
    private Map<String, String> lookUpAuthorNames(final List<GlobalParameterHistory> histories) {
        final Set<String> authorIds = new LinkedHashSet<>();
        for (GlobalParameterHistory h : histories) {
            if (ExportCells.isIdentifier(h.getUpdatedBy())) {
                authorIds.add(h.getUpdatedBy());
            }
        }
        if (authorIds.isEmpty()) {
            return Map.of();
        }
        final Map<String, String> names = nameResolver.studentNames(authorIds);
        return names != null ? names : Map.of();
    }

    private static String authorLabel(final String updatedBy, final Map<String, String> names) {
        if (updatedBy == null || updatedBy.isBlank()) {
            return AUTHOR_FALLBACK;
        }
        if (!ExportCells.isIdentifier(updatedBy)) {
            return SYSTEM_MARKER.matcher(updatedBy).matches() ? updatedBy : AUTHOR_FALLBACK;
        }
        final String name = names.get(updatedBy);
        // An id never reaches a cell: with no name, the label is neutral.
        return ExportCells.isUsableName(name) ? name : AUTHOR_FALLBACK;
    }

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
