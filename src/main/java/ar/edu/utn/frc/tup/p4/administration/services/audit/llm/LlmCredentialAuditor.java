package ar.edu.utn.frc.tup.p4.administration.services.audit.llm;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActor;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorResolver;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditCorrelationResolver;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditKeys;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord.AuditRecordBuilder;
import ar.edu.utn.frc.tup.p4.administration.services.audit.FacadeAuditWriter;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Records remote credential mutations using only safe summary metadata. */
@Component
@RequiredArgsConstructor
public class LlmCredentialAuditor {

    /** Independent transaction writer for already completed remote actions. */
    private final FacadeAuditWriter writer;
    /** Shared trusted actor identity policy. */
    private final AuditActorResolver actorResolver;
    /** Trusted request and trace correlation. */
    private final AuditCorrelationResolver correlationResolver;

    /** Records successful creation without access to configuration or secrets.
     * @param summary safe metadata returned by T07
     */
    public void created(final ProviderCredentialSummaryDto summary) {
        Map<String, Object> after = metadata(summary.getCredentialId(), summary);
        after.put("credentials_provided", true);
        writer.write(record(summary.getCredentialId(), summary)
                .eventType(AuditActions.LLM_CREDENTIAL_CREATED).newValue(after).build());
    }

    /** Records successful disabling using metadata read before the remote call.
     * @param credentialId disabled credential identifier
     * @param summary prior metadata, or null when absent from the remote list
     */
    public void deleted(final UUID credentialId, final ProviderCredentialSummaryDto summary) {
        writer.write(record(credentialId, summary).eventType(AuditActions.LLM_CREDENTIAL_DELETED)
                .oldValue(summary == null ? null : metadata(credentialId, summary))
                .newValue(Map.of("status", "DISABLED")).build());
    }

    /** Explicitly allowlists metadata instead of serializing upstream objects.
     * @param credentialId credential identifier
     * @param summary optional safe summary
     * @return plain snapshot with no request data
     */
    private Map<String, Object> metadata(final UUID credentialId, final ProviderCredentialSummaryDto summary) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("credential_id", credentialId.toString());
        if (summary != null) {
            values.put("provider_key", summary.getProviderKey());
            values.put("display_name", summary.getDisplayName());
            values.put("status", summary.getStatus());
        }
        return values;
    }

    /** Builds trusted routing fields after the remote mutation has succeeded.
     * @param credentialId credential identifier for the readable fallback
     * @param summary optional safe display metadata
     * @return common fields without snapshots or an action
     */
    private AuditRecordBuilder record(final UUID credentialId, final ProviderCredentialSummaryDto summary) {
        String key = entityKey(credentialId, summary);
        String label = summary != null && StringUtils.hasText(summary.getDisplayName())
                ? summary.getDisplayName() : null;
        AuditActor actor = actorResolver.current();
        return AuditRecord.builder()
                .organizationId(OrganizationContext.requireOrganizationId())
                .entityType(AuditEntityTypes.LLM_CREDENTIAL)
                .entityKey(key)
                .entityLabel(label)
                .actorId(actor.getActorId())
                .actorRole(actor.getActorRole())
                .actorKind(actor.getActorKind())
                .correlationId(correlationResolver.current());
    }

    /** Uses human metadata when complete, otherwise a prefixed short ID.
     * @param credentialId credential identifier
     * @param summary optional safe display metadata
     * @return readable credential key, never a bare UUID
     */
    private String entityKey(final UUID credentialId, final ProviderCredentialSummaryDto summary) {
        if (summary != null && StringUtils.hasText(summary.getProviderKey())
                && StringUtils.hasText(summary.getDisplayName())) {
            return AuditKeys.credential(summary.getProviderKey(), summary.getDisplayName());
        }
        return AuditKeys.credential(credentialId);
    }
}
