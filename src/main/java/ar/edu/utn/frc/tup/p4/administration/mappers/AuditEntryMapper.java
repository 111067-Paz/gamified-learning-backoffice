package ar.edu.utn.frc.tup.p4.administration.mappers;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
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
        return baseOf(row)
                .eventType(AuditActions.PARAMETER_CHANGED)
                .entityType(AuditEntityTypes.GLOBAL_PARAMETER)
                .summaryLabel(StringUtils.hasText(parameterName) ? parameterName : row.getParamKey())
                .oldValue(previous == null ? null : previous.getValue())
                .newValue(row.getValue())
                .build();
    }

    /**
     * Maps the first version of a created definition to its creation entry.
     * @param row version 1 the creation wrote in the history
     * @param definition definition created from the catalogue
     * @return the entry with no "before" and the definition as "after"
     */
    public AuditEntryDto toDefinitionCreatedEntry(GlobalParameterHistory row, ParameterDefinition definition) {
        if (row == null || definition == null) {
            return null;
        }
        // The same fields as the PARAMETER_DEFINITION_CREATED event, so the
        // diff shows what the ADMIN filled in the creation form.
        Map<String, Object> created = new LinkedHashMap<>();
        created.put("param_key", definition.getParamKey());
        created.put("name", definition.getName());
        created.put("description", definition.getDescription());
        created.put("owner_microservice", definition.getOwnerMicroservice());
        created.put("parameter_type", definition.getParameterType());
        created.put("value_type", definition.getValueType());
        created.put("validation_rules", definition.getValidationRules());
        created.put("default_value", definition.getDefaultValue());
        created.put("status", definition.getStatus());
        return baseOf(row)
                .eventType(AuditActions.PARAMETER_DEFINITION_CREATED)
                .entityType(AuditEntityTypes.PARAMETER_DEFINITION)
                .summaryLabel(StringUtils.hasText(definition.getName())
                        ? definition.getName() : row.getParamKey())
                .oldValue(null)
                .newValue(created)
                .build();
    }

    /**
     * Maps the creation of an organization-owned definition without reading
     * global history.
     * @param definition definition belonging to the requested organization
     * @return creation entry, or null for null
     */
    public AuditEntryDto toOrganizationDefinitionCreatedEntry(OrganizationParameterDefinition definition) {
        if (definition == null) {
            return null;
        }
        GlobalParameterHistory row = GlobalParameterHistory.builder()
                .id(definition.getId()).paramKey(definition.getParamKey())
                .updatedAt(definition.getCreatedAt()).updatedBy(definition.getCreatedBy())
                .version(1).value(definition.getDefaultValue()).build();
        ParameterDefinition metadata = ParameterDefinition.builder()
                .paramKey(definition.getParamKey()).name(definition.getName())
                .description(definition.getDescription()).ownerMicroservice(definition.getOwnerMicroservice())
                .parameterType(definition.getParameterType()).valueType(definition.getValueType())
                .validationRules(definition.getValidationRules()).defaultValue(definition.getDefaultValue())
                .status(definition.getStatus()).build();
        return toDefinitionCreatedEntry(row, metadata);
    }

    /**
     * Fields every entry of a history row shares.
     * @param row version of a parameter
     * @return the builder with id, time, actor, source, payload and key
     */
    private static AuditEntryDto.AuditEntryDtoBuilder baseOf(GlobalParameterHistory row) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("resource", row.getParamKey());
        payload.put("version", row.getVersion());
        payload.put("reason", row.getReason());
        payload.put("value", row.getValue());
        return AuditEntryDto.builder()
                .eventId(row.getId() == null ? null : row.getId().toString())
                .occurredAt(row.getUpdatedAt() == null
                        ? null : row.getUpdatedAt().toInstant(ZoneOffset.UTC).toString())
                .actorId(row.getUpdatedBy())
                .source(SOURCE)
                .payload(payload)
                .entityKey(row.getParamKey());
    }
}
