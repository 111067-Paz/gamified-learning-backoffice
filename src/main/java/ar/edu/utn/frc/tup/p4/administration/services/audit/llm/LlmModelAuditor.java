package ar.edu.utn.frc.tup.p4.administration.services.audit.llm;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActor;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorResolver;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditCorrelationResolver;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditKeys;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord;
import ar.edu.utn.frc.tup.p4.administration.services.audit.FacadeAuditWriter;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Records successful T07 model mutations in independent local transactions. */
@Component
@RequiredArgsConstructor
public class LlmModelAuditor {

    /** Explicit marker for display metadata unavailable from T07. */
    private static final String UNKNOWN = "unknown";
    /** Independent writer for actions which cannot be rolled back remotely. */
    private final FacadeAuditWriter writer;
    /** Shared trusted identity policy. */
    private final AuditActorResolver actorResolver;
    /** Shared trusted request correlation. */
    private final AuditCorrelationResolver correlationResolver;

    /** Records the deployed model, never credential contents.
     * @param model successful T07 response
     * @param credentialId safe reference from the deployment request
     */
    public void created(LlmModelDto model, UUID credentialId) {
        Map<String, Object> after = snapshot(model.getId(), model);
        after.put("credential_id", text(credentialId));
        record(AuditActions.LLM_MODEL_CREATED, model.getId(), model, null, after);
    }

    /** Records activation using prior metadata when the pre-read succeeded.
     * @param modelId requested model identifier
     * @param before target before activation, or null
     * @param previousActive displaced model, or null
     * @param after successful activation response
     */
    public void activated(UUID modelId, LlmModelDto before,
                          LlmModelDto previousActive, LlmModelDto after) {
        Map<String, Object> oldValue = new LinkedHashMap<>();
        oldValue.put("id", text(modelId));
        oldValue.put("status", before == null ? null : text(before.getStatus()));
        oldValue.put("previous_active_model_id", previousActive == null ? null : text(previousActive.getId()));
        oldValue.put("previous_active_label", previousActive == null ? null : label(previousActive.getId(), previousActive));
        Map<String, Object> newValue = new LinkedHashMap<>();
        newValue.put("id", text(modelId));
        newValue.put("status", text(after.getStatus()));
        record(AuditActions.LLM_MODEL_ACTIVATED, modelId,
                before == null ? after : before, oldValue, newValue);
    }

    /** Records successful deletion with safe metadata from its pre-read.
     * @param modelId requested model identifier
     * @param before target before deletion, or null
     */
    public void deleted(UUID modelId, LlmModelDto before) {
        record(AuditActions.LLM_MODEL_DELETED, modelId, before, snapshot(modelId, before), null);
    }

    /** Builds only allowlisted plain values, including readable max_tokens.
     * @param modelId known remote identifier
     * @param model optional remote metadata
     * @return independent snapshot, never a DTO
     */
    private Map<String, Object> snapshot(UUID modelId, LlmModelDto model) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", text(modelId));
        value.put("provider", model == null ? null : model.getProvider());
        value.put("model_name", model == null ? null : model.getModelName());
        value.put("model_version", model == null ? null : model.getModelVersion());
        value.put("function", model == null ? null : text(model.getFunction()));
        value.put("status", model == null ? null : text(model.getStatus()));
        value.put("temperature", model == null ? null : model.getTemperature());
        value.put("max_tokens", model == null ? null : model.getMaxTokens());
        return value;
    }

    /** Writes common routing metadata after remote success.
     * @param action successful action
     * @param modelId remote identifier
     * @param model optional display metadata
     * @param before safe prior snapshot
     * @param after safe resulting snapshot
     */
    private void record(String action, UUID modelId, LlmModelDto model,
                        Map<String, Object> before, Map<String, Object> after) {
        AuditActor actor = actorResolver.current();
        String provider = known(model == null ? null : model.getProvider(), UNKNOWN);
        String name = known(model == null ? null : model.getModelName(), "model-" + modelId);
        String version = known(model == null ? null : model.getModelVersion(), UNKNOWN);
        writer.write(AuditRecord.builder()
                .organizationId(OrganizationContext.requireOrganizationId())
                .eventType(action).entityType(AuditEntityTypes.LLM_MODEL)
                .entityKey(AuditKeys.model(provider, name, version))
                .entityLabel(label(modelId, model))
                .actorId(actor.getActorId()).actorRole(actor.getActorRole()).actorKind(actor.getActorKind())
                .correlationId(correlationResolver.current())
                .oldValue(before).newValue(after).build());
    }

    /** Keeps the human label available even when T07 omits optional metadata.
     * @param modelId known identifier
     * @param model optional display metadata
     * @return label at the moment of the action
     */
    private String label(UUID modelId, LlmModelDto model) {
        return known(model == null ? null : model.getModelName(), "model-" + modelId) + " "
                + known(model == null ? null : model.getModelVersion(), UNKNOWN) + " ("
                + known(model == null ? null : model.getProvider(), UNKNOWN) + ")";
    }

    /** Converts identifiers and enums to plain nullable strings.
     * @param value identifier or enum
     * @return plain string, or null
     */
    private String text(Object value) {
        return value == null ? null : value.toString();
    }

    /** Supplies an explicit fallback without altering snapshot values.
     * @param value optional display component
     * @param fallback known fallback component
     * @return nonblank display component
     */
    private String known(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
