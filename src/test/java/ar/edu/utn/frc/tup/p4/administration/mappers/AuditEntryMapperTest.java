package ar.edu.utn.frc.tup.p4.administration.mappers;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Field-by-field tests of the history row to audit entry mapping (FX-03).
 */
@Tag("unit")
class AuditEntryMapperTest {

    private static final UUID ROW_ID = UUID.fromString("7f6b4a52-2b8e-4c0f-9a51-6d0c0b2f1a10");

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

    @Test
    @DisplayName("toEntry maps every field of a history row to a PARAMETER_CHANGED entry")
    void toEntry_completeRow_mapsEveryField() {
        // GIVEN
        GlobalParameterHistory row = row();

        // WHEN
        AuditEntryDto entry = mapper.toEntry(row);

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
    }

    @Test
    @DisplayName("toEntry keeps nulls of a row without id or date instead of failing")
    void toEntry_rowWithoutIdOrDate_keepsNulls() {
        // GIVEN
        GlobalParameterHistory incomplete = row();
        incomplete.setId(null);
        incomplete.setUpdatedAt(null);

        // WHEN
        AuditEntryDto entry = mapper.toEntry(incomplete);

        // THEN
        assertThat(entry.getEventId()).isNull();
        assertThat(entry.getOccurredAt()).isNull();
        assertThat(entry.getActorId()).isEqualTo("usr-admin-1");
    }

    @Test
    @DisplayName("toEntry returns null for a null row")
    void toEntry_nullRow_returnsNull() {
        // GIVEN / WHEN
        AuditEntryDto entry = mapper.toEntry(null);

        // THEN
        assertThat(entry).isNull();
    }
}
