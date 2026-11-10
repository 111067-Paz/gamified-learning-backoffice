package ar.edu.utn.frc.tup.p4.administration.mappers;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Field-by-field tests of the history row to audit entry mapping (FX-03, S3-13).
 */
@Tag("unit")
class AuditEntryMapperTest {

    private static final UUID ROW_ID = UUID.fromString("7f6b4a52-2b8e-4c0f-9a51-6d0c0b2f1a10");

    private static final String NAME = "Tiempo maximo por desafio";

    private final AuditEntryMapper mapper = new AuditEntryMapper();

    private static GlobalParameterHistory row() {
        return GlobalParameterHistory.builder()
                .id(ROW_ID)
                .paramKey("PAR-13")
                .value(Map.of("max", 5))
                .version(3)
                .reason("Meeting adjustment")
                .updatedBy("usr-admin-1")
                .updatedAt(LocalDateTime.of(2026, 10, 6, 15, 30, 0))
                .build();
    }

    private static GlobalParameterHistory previous() {
        return GlobalParameterHistory.builder()
                .paramKey("PAR-13")
                .value(Map.of("max", 3))
                .version(2)
                .build();
    }

    @Test
    @DisplayName("toEntry maps every field of a history row to a PARAMETER_CHANGED entry")
    void toEntry_completeRow_mapsEveryField() {
        // GIVEN
        GlobalParameterHistory row = row();

        // WHEN
        AuditEntryDto entry = mapper.toEntry(row, previous(), NAME);

        // THEN
        assertThat(entry.getEventId()).isEqualTo(ROW_ID.toString());
        assertThat(entry.getEventType()).isEqualTo("PARAMETER_CHANGED");
        assertThat(entry.getOccurredAt()).isEqualTo("2026-10-06T15:30:00Z");
        assertThat(entry.getActorId()).isEqualTo("usr-admin-1");
        assertThat(entry.getRole()).isNull();
        assertThat(entry.getCorrelationId()).isNull();
        assertThat(entry.getSource()).isEqualTo(AuditEntryMapper.SOURCE).isEqualTo("backoffice-service");
        assertThat(entry.getPayload()).isEqualTo(Map.of(
                "resource", "PAR-13",
                "version", 3,
                "reason", "Meeting adjustment",
                "value", Map.of("max", 5)));
        assertThat(List.copyOf(entry.getPayload().keySet()))
                .containsExactly("resource", "version", "reason", "value");
        assertThat(entry.getEntityType()).isEqualTo("GLOBAL_PARAMETER");
        assertThat(entry.getEntityKey()).isEqualTo("PAR-13");
        assertThat(entry.getSummaryLabel()).isEqualTo(NAME);
        assertThat(entry.getOldValue()).isEqualTo(Map.of("max", 3));
        assertThat(entry.getNewValue()).isEqualTo(Map.of("max", 5));
    }

    @Test
    @DisplayName("toEntry leaves old_value null for the first version of a parameter")
    void toEntry_withoutPreviousVersion_leavesOldValueNull() {
        // GIVEN
        GlobalParameterHistory row = row();

        // WHEN
        AuditEntryDto entry = mapper.toEntry(row, null, NAME);

        // THEN
        assertThat(entry.getOldValue()).isNull();
        assertThat(entry.getNewValue()).isEqualTo(Map.of("max", 5));
    }

    @ParameterizedTest(name = "name \"{0}\" falls back to the key")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("toEntry labels the entry with the parameter key when its name is unknown")
    void toEntry_withoutName_labelsWithTheKey(String name) {
        // GIVEN
        GlobalParameterHistory row = row();

        // WHEN
        AuditEntryDto entry = mapper.toEntry(row, previous(), name);

        // THEN
        assertThat(entry.getSummaryLabel()).isEqualTo("PAR-13");
    }

    @Test
    @DisplayName("toEntry keeps nulls of a row without id or date instead of failing")
    void toEntry_rowWithoutIdOrDate_keepsNulls() {
        // GIVEN
        GlobalParameterHistory incomplete = row();
        incomplete.setId(null);
        incomplete.setUpdatedAt(null);

        // WHEN
        AuditEntryDto entry = mapper.toEntry(incomplete, null, null);

        // THEN
        assertThat(entry.getEventId()).isNull();
        assertThat(entry.getOccurredAt()).isNull();
        assertThat(entry.getActorId()).isEqualTo("usr-admin-1");
    }

    @Test
    @DisplayName("toEntry returns null for a null row")
    void toEntry_nullRow_returnsNull() {
        // GIVEN / WHEN
        AuditEntryDto entry = mapper.toEntry(null, previous(), NAME);

        // THEN
        assertThat(entry).isNull();
    }

    private static ParameterDefinition definition() {
        return ParameterDefinition.builder()
                .paramKey("PAR-30")
                .name("Characters per unit")
                .description("Most characters of a unit statement")
                .ownerMicroservice("T10_ROADMAP")
                .parameterType("COURSE")
                .valueType("INTEGER")
                .validationRules(Map.of("min", 1, "max", 500))
                .defaultValue(250)
                .status("ACTIVE")
                .createdBy("usr-admin-1")
                .build();
    }

    @Test
    @DisplayName("toDefinitionCreatedEntry maps the creation with no before and the definition as after")
    void toDefinitionCreatedEntry_createdDefinition_mapsEveryField() {
        // GIVEN
        GlobalParameterHistory firstVersion = row();
        firstVersion.setParamKey("PAR-30");
        firstVersion.setVersion(1);
        firstVersion.setValue(250);

        // WHEN
        AuditEntryDto entry = mapper.toDefinitionCreatedEntry(firstVersion, definition());

        // THEN
        assertThat(entry.getEventId()).isEqualTo(ROW_ID.toString());
        assertThat(entry.getEventType()).isEqualTo("PARAMETER_DEFINITION_CREATED");
        assertThat(entry.getOccurredAt()).isEqualTo("2026-10-06T15:30:00Z");
        assertThat(entry.getActorId()).isEqualTo("usr-admin-1");
        assertThat(entry.getSource()).isEqualTo("backoffice-service");
        assertThat(entry.getEntityType()).isEqualTo("PARAMETER_DEFINITION");
        assertThat(entry.getEntityKey()).isEqualTo("PAR-30");
        assertThat(entry.getSummaryLabel()).isEqualTo("Characters per unit");
        assertThat(entry.getOldValue()).isNull();
        assertThat(entry.getNewValue()).isEqualTo(Map.of(
                "param_key", "PAR-30",
                "name", "Characters per unit",
                "description", "Most characters of a unit statement",
                "owner_microservice", "T10_ROADMAP",
                "parameter_type", "COURSE",
                "value_type", "INTEGER",
                "validation_rules", Map.of("min", 1, "max", 500),
                "default_value", 250,
                "status", "ACTIVE"));
        assertThat(entry.getPayload()).containsEntry("resource", "PAR-30").containsEntry("version", 1);
    }

    @Test
    @DisplayName("toDefinitionCreatedEntry labels with the key a definition without name")
    void toDefinitionCreatedEntry_definitionWithoutName_labelsWithTheKey() {
        // GIVEN
        ParameterDefinition unnamed = definition();
        unnamed.setName(" ");

        // WHEN
        AuditEntryDto entry = mapper.toDefinitionCreatedEntry(row(), unnamed);

        // THEN
        assertThat(entry.getSummaryLabel()).isEqualTo("PAR-13");
    }

    @Test
    @DisplayName("toDefinitionCreatedEntry returns null without a row or a definition")
    void toDefinitionCreatedEntry_missingRowOrDefinition_returnsNull() {
        // GIVEN / WHEN / THEN
        assertThat(mapper.toDefinitionCreatedEntry(null, definition())).isNull();
        assertThat(mapper.toDefinitionCreatedEntry(row(), null)).isNull();
    }
    @Test
    @DisplayName("An organization-owned definition maps every creation field and both source constants")
    void toOrganizationDefinitionCreatedEntry_completeDefinition_mapsEveryField() {
        // GIVEN
        OrganizationParameterDefinition definition = new OrganizationParameterDefinition();
        definition.setId(ROW_ID);
        definition.setOrganizationId(UUID.randomUUID());
        definition.setParamKey("org.limit");
        definition.setName("Own limit");
        definition.setDescription("Limit description");
        definition.setOwnerMicroservice("backoffice-service");
        definition.setParameterType("COURSE");
        definition.setValueType("INTEGER");
        definition.setValidationRules(Map.of("min", 1));
        definition.setDefaultValue(5);
        definition.setStatus("ACTIVE");
        definition.setCreatedAt(LocalDateTime.of(2026, 10, 6, 15, 30));
        definition.setCreatedBy("creator");
        // WHEN
        AuditEntryDto entry = mapper.toOrganizationDefinitionCreatedEntry(definition);
        // THEN
        assertThat(entry.getEventId()).isEqualTo(ROW_ID.toString());
        assertThat(entry.getOccurredAt()).isEqualTo("2026-10-06T15:30:00Z");
        assertThat(entry.getActorId()).isEqualTo("creator");
        assertThat(entry.getSource()).isEqualTo(AuditEntryMapper.SOURCE);
        assertThat(entry.getEventType()).isEqualTo("PARAMETER_DEFINITION_CREATED");
        assertThat(entry.getEntityType()).isEqualTo("PARAMETER_DEFINITION");
        assertThat(entry.getEntityKey()).isEqualTo("org.limit");
        assertThat(entry.getSummaryLabel()).isEqualTo("Own limit");
        assertThat(entry.getOldValue()).isNull();
        assertThat(entry.getNewValue()).isEqualTo(Map.of(
                "param_key", "org.limit", "name", "Own limit", "description", "Limit description",
                "owner_microservice", "backoffice-service", "parameter_type", "COURSE", "value_type", "INTEGER",
                "validation_rules", Map.of("min", 1), "default_value", 5, "status", "ACTIVE"));
        assertThat(entry.getPayload()).containsEntry("resource", "org.limit")
                .containsEntry("version", 1).containsEntry("value", 5).containsEntry("reason", null);
        assertThat(entry.getRole()).isNull();
        assertThat(entry.getCorrelationId()).isNull();
    }

    @Test
    @DisplayName("A missing organization-owned definition maps to null")
    void toOrganizationDefinitionCreatedEntry_nullDefinition_returnsNull() {
        // GIVEN / WHEN / THEN
        assertThat(mapper.toOrganizationDefinitionCreatedEntry(null)).isNull();
    }


}
