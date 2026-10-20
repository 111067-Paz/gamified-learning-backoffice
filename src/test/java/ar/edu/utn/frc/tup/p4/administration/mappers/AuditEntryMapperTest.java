package ar.edu.utn.frc.tup.p4.administration.mappers;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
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
}
