package ar.edu.utn.frc.tup.p4.reporting.services.audit;

import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorKind;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditCourseIds;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditKeys;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecorder;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/** Builds threshold audit entries inside the caller's local transaction. */
@Component
@RequiredArgsConstructor
public class AlertThresholdAuditor {

    /** Prefix used by the trusted Gateway authentication filter. */
    private static final String ROLE_PREFIX = "ROLE_";

    /** Only persistence boundary; reporting never accesses audit repositories. */
    private final AuditRecorder recorder;

    /** Records a persisted creation.
     * @param threshold saved threshold
     */
    public void created(AlertThreshold threshold) {
        record(AuditActions.ALERT_THRESHOLD_CREATED, threshold, null, snapshot(threshold));
    }

    /** Records a persisted change with its independent previous snapshot.
     * @param threshold updated threshold
     * @param before snapshot taken before mutation
     */
    public void updated(AlertThreshold threshold, Map<String, Object> before) {
        record(AuditActions.ALERT_THRESHOLD_UPDATED, threshold, before, snapshot(threshold));
    }

    /** Records a successful soft deletion without losing its enabled state.
     * @param threshold soft-deleted threshold
     * @param before snapshot taken before disabling
     */
    public void deleted(AlertThreshold threshold, Map<String, Object> before) {
        record(AuditActions.ALERT_THRESHOLD_DELETED, threshold, before, Map.of("deleted", true));
    }

    /** Copies configurable fields as nullable plain values, never a DTO.
     * @param threshold threshold to copy
     * @return independent full snapshot
     */
    public static Map<String, Object> snapshot(AlertThreshold threshold) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", threshold.getId() == null ? null : threshold.getId().toString());
        snapshot.put("indicator", threshold.getIndicator().name());
        snapshot.put("course_id", threshold.getCourseId());
        snapshot.put("min_value", threshold.getMinValue());
        snapshot.put("max_value", threshold.getMaxValue());
        snapshot.put("enabled", threshold.isEnabled());
        snapshot.put("duration_minutes", threshold.getDurationMinutes());
        return snapshot;
    }

    /** Uses the same authenticated principal as report scope authorization.
     * @param eventType successful action
     * @param threshold action target
     * @param before nullable previous snapshot
     * @param after resulting snapshot
     */
    private void record(String eventType, AlertThreshold threshold,
                        Map<String, Object> before, Map<String, Object> after) {
        Authentication actor = SecurityContextHolder.getContext().getAuthentication();
        String role = actor == null ? null : actor.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .sorted().map(authority -> authority.substring(ROLE_PREFIX.length()))
                .findFirst().orElse(null);
        recorder.record(AuditRecord.builder()
                .organizationId(OrganizationContext.requireOrganizationId())
                .eventType(eventType).entityType(AuditEntityTypes.ALERT_THRESHOLD)
                .entityKey(AuditKeys.threshold(threshold.getIndicator().name(), threshold.getCourseId()))
                .entityLabel(threshold.getIndicator().name())
                .courseId(AuditCourseIds.parseOrNull(threshold.getCourseId()))
                .actorId(actor == null ? null : actor.getName()).actorRole(role)
                .actorKind("MS".equals(role) ? AuditActorKind.SERVICE : AuditActorKind.PERSON)
                .oldValue(before).newValue(after).build());
    }
}
