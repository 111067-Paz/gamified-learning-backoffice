package ar.edu.utn.frc.tup.p4.administration.mappers;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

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
     * Maps a history row to its PARAMETER_CHANGED entry (S3-13).
     *
     * @param row version of a parameter; updatedAt is read as UTC
     * @param previous version right before row, or null for the first
     * @param parameterName parameter name; the key is shown when blank
     * @return the entry with its value before and after, null for null
     */
    public AuditEntryDto toEntry(GlobalParameterHistory row, GlobalParameterHistory previous, String parameterName) {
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
                .entityType(AuditEntityTypes.GLOBAL_PARAMETER)
                .entityKey(row.getParamKey())
                .summaryLabel(StringUtils.hasText(parameterName) ? parameterName : row.getParamKey())
                .oldValue(previous == null ? null : previous.getValue())
                .newValue(row.getValue())
                .build();
    }
}
