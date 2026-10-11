package ar.edu.utn.frc.tup.p4.administration.mappers;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Maps a version of the global parameter history to the administrative audit
 * entry GET /audit serves (FX-03). The history keeps neither the role nor the
 * correlation id of the change, so both stay null.
 */
@Component
@NoArgsConstructor
public class AuditEntryMapper {

    /** Name of this service as the source of its audit entries. */
    public static final String SOURCE = "backoffice-service";

    /**
     * Maps one history row to the PARAMETER_CHANGED entry the front reads.
     *
     * @param row version of a global parameter; {@code updatedAt} is read as UTC
     * @return the audit entry of that version, or null for a null row
     */
    public AuditEntryDto toEntry(GlobalParameterHistory row) {
        if (row == null) {
            return null;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("resource", row.getParamKey());
        payload.put("version", row.getVersion());
        payload.put("reason", row.getReason());
        payload.put("value", row.getValue());
        return AuditEntryDto.builder()
                .eventId(row.getId() == null ? null : row.getId().toString())
                .eventType(AuditActions.PARAMETER_CHANGED)
                .occurredAt(row.getUpdatedAt() == null
                        ? null : row.getUpdatedAt().toInstant(ZoneOffset.UTC).toString())
                .actorId(row.getUpdatedBy())
                .source(SOURCE)
                .payload(payload)
                .build();
    }
}
