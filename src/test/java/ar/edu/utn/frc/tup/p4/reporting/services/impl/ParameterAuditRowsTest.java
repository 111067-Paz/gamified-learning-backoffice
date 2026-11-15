package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.AuditEntry;
import ar.edu.utn.frc.tup.p4.administration.services.AuditExportReadService;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Tests audit cells independently of persistence and directory adapters. */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Audit export rows")
class ParameterAuditRowsTest {
    /** Owning organization. */
    private static final UUID ORGANIZATION = new UUID(0, 1);
    /** Person identifier used only for directory lookup. */
    private static final String ACTOR = "10000000-0000-4000-8000-000000000001";
    /** Administration read boundary. */
    @Mock
    private AuditExportReadService reader;
    /** Directory adapter. */
    @Mock
    private ExportNameResolver names;
    /** Report time configuration. */
    @Mock
    private ReportEngineProperties properties;
    /** JSON snapshot serializer. */
    @Mock
    private ObjectMapper mapper;
    /** Subject under test. */
    @InjectMocks
    private ParameterAuditRows rows;

    /** Checks column order, historical names, creations and repository order. */
    @Test
    @DisplayName("Stored actor names win and creation rows retain database order")
    void build_creationsAndStoredNames_preservesOrderAndColumns() {
        // GIVEN
        AuditEntry creation = entry("Historical name");
        creation.setEventType("PARAMETER_DEFINITION_CREATED");
        creation.setNewValue("Created");
        creation.setOccurredAt(Instant.parse("2026-10-01T12:00:00Z"));
        AuditEntry change = entry("Another historical name");
        change.setOldValue("Before");
        when(properties.getZoneId()).thenReturn(ZoneOffset.UTC);
        when(reader.findEntries(AuditHistoryFilter.NONE, "entity_name,asc", ORGANIZATION,
                ParameterAuditRows.MAX_AUDIT_ROWS)).thenReturn(List.of(creation, change));
        // WHEN
        List<List<String>> result = rows.build(null, "entity_name,asc", ORGANIZATION);
        // THEN
        assertThat(result.get(0)).containsExactly("PARAMETER_DEFINITION_CREATED", "GLOBAL_PARAMETER", "PAR-12",
                "Lives", "", "Created", "Reason", "Historical name", "01/10/2026 12:00");
        assertThat(result.get(1).get(4)).isEqualTo("Before");
        assertThat(result.get(1).get(7)).isEqualTo("Another historical name");
        verifyNoInteractions(names, mapper);
    }

    /** Checks name fallback and never exposes an identifier as a name.
     * @param name unusable directory response
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", ACTOR, "Name 10000000-0000-4000-8000-000000000001"})
    @DisplayName("Unusable stored and directory names use a neutral label")
    void build_unusableNames_usesNeutralLabel(String name) {
        // GIVEN
        AuditEntry entry = entry(ACTOR);
        when(reader.findEntries(any(), any(), eq(ORGANIZATION), eq(ParameterAuditRows.MAX_AUDIT_ROWS)))
                .thenReturn(List.of(entry));
        when(names.studentNames(Set.of(ACTOR), ORGANIZATION))
                .thenReturn(name == null ? null : Map.of(ACTOR, name));
        // WHEN
        List<List<String>> result = rows.build(null, "occurred_at,desc", ORGANIZATION);
        // THEN
        assertThat(result.getFirst().get(7)).isEqualTo("Usuario sin nombre");
    }

    /** Missing historical actors are resolved in a single batch. */
    @Test
    @DisplayName("Missing historical names use one batched directory call")
    void build_missingStoredNames_usesDirectoryBatch() {
        // GIVEN
        when(reader.findEntries(AuditHistoryFilter.NONE, null, ORGANIZATION, ParameterAuditRows.MAX_AUDIT_ROWS))
                .thenReturn(List.of(entry(null), entry(" ")));
        when(names.studentNames(Set.of(ACTOR), ORGANIZATION)).thenReturn(Map.of(ACTOR, "Directory name"));
        // WHEN
        List<List<String>> result = rows.build(null, ORGANIZATION);
        // THEN
        assertThat(result).allSatisfy(row -> assertThat(row.get(7)).isEqualTo("Directory name"));
        verify(names).studentNames(Set.of(ACTOR), ORGANIZATION);
    }

    /** Values and reasons retain text around redacted identifiers. */
    @Test
    @DisplayName("JSON snapshots and reasons redact UUIDs without losing surrounding text")
    void build_identifiersInSnapshots_redactsIdentifiers() throws JsonProcessingException {
        // GIVEN
        AuditEntry entry = entry("Name");
        entry.setOldValue(Map.of("user", ACTOR));
        entry.setNewValue("after " + ACTOR);
        entry.setReason("reason " + ACTOR);
        when(mapper.writeValueAsString(entry.getOldValue())).thenReturn("{\"user\":\"" + ACTOR + "\"}");
        when(reader.findEntries(AuditHistoryFilter.NONE, null, ORGANIZATION, ParameterAuditRows.MAX_AUDIT_ROWS))
                .thenReturn(List.of(entry));
        // WHEN
        List<String> result = rows.build(null, ORGANIZATION).getFirst();
        // THEN
        assertThat(result.get(4)).isEqualTo("{\"user\":\"[id]\"}");
        assertThat(result.get(5)).isEqualTo("after [id]");
        assertThat(result.get(6)).isEqualTo("reason [id]");
    }

    /** Serialization errors still leave a readable, redacted cell. */
    @Test
    @DisplayName("Serialization failure falls back safely and missing actors remain neutral")
    void build_serializerFailure_redactsFallback() throws JsonProcessingException {
        // GIVEN
        AuditEntry entry = entry(null);
        entry.setActorId(null);
        entry.setNewValue(Map.of("user", ACTOR));
        when(mapper.writeValueAsString(entry.getNewValue())).thenThrow(new JsonProcessingException("Failure") { });
        when(reader.findEntries(AuditHistoryFilter.NONE, null, ORGANIZATION, ParameterAuditRows.MAX_AUDIT_ROWS))
                .thenReturn(List.of(entry));
        // WHEN
        List<String> result = rows.build(null, ORGANIZATION).getFirst();
        // THEN
        assertThat(result.get(5)).contains("[id]").doesNotContain(ACTOR);
        assertThat(result.get(7)).isEqualTo("Usuario sin nombre");
        verifyNoInteractions(names);
    }

    /** System markers retain the established human-readable fallback. */
    @Test
    @DisplayName("System actor markers are preserved")
    void build_systemActor_keepsMarker() {
        // GIVEN
        AuditEntry entry = entry(null);
        entry.setActorId("SYSTEM_ALIGN");
        when(reader.findEntries(AuditHistoryFilter.NONE, null, ORGANIZATION, ParameterAuditRows.MAX_AUDIT_ROWS))
                .thenReturn(List.of(entry));
        // WHEN
        List<String> result = rows.build(null, ORGANIZATION).getFirst();
        // THEN
        assertThat(result.get(7)).isEqualTo("SYSTEM_ALIGN");
        verifyNoInteractions(names);
    }

    /** Precheck limit delegates using the shared MAX_AUDIT_ROWS constant. */
    @Test
    @DisplayName("exceedsLimit forwards the normalized filter, tenant and MAX_AUDIT_ROWS cap")
    void exceedsLimit_withFilter_delegatesWithMaxAuditRows() {
        // GIVEN
        when(reader.exceedsLimit(AuditHistoryFilter.NONE, ORGANIZATION, ParameterAuditRows.MAX_AUDIT_ROWS))
                .thenReturn(true);
        // WHEN
        boolean result = rows.exceedsLimit(null, ORGANIZATION);
        // THEN
        assertThat(result).isTrue();
        verify(reader).exceedsLimit(AuditHistoryFilter.NONE, ORGANIZATION, ParameterAuditRows.MAX_AUDIT_ROWS);
    }

    /** Creates an audit entry without invoking any recorder.
     * @param actorName stored historical name
     * @return fixture row
     */
    private static AuditEntry entry(String actorName) {
        AuditEntry entry = new AuditEntry();
        entry.setOrganizationId(ORGANIZATION);
        entry.setEventType("PARAMETER_CHANGED");
        entry.setEntityType("GLOBAL_PARAMETER");
        entry.setEntityKey("PAR-12");
        entry.setEntityLabel("Lives");
        entry.setActorId(ACTOR);
        entry.setActorName(actorName);
        entry.setReason("Reason");
        return entry;
    }
}
