package ar.edu.utn.frc.tup.p4.administration.dtos.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Map;

/**
 * Administrative action audited on identity.audit (S2 2.3). Shared fields keep
 * the names of the PARAMETER_CHANGED payload; version (parameters only) and
 * clientIp (PII) are left out. The schema is still to be agreed with T01.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdministrativeAuditEventDto {

    /** Audited action in SCREAMING_SNAKE_CASE; it is also the eventType. */
    private String action;

    /** Kind of resource affected, for example LLM_PROVIDER_CREDENTIAL. */
    private String target;

    /** Identifier of the affected resource. */
    private String targetKey;

    /** Snapshot before the action; sensitive keys are masked on publish. */
    private Map<String, Object> oldValue;

    /** Snapshot after the action; sensitive keys are masked on publish. */
    private Map<String, Object> newValue;

    /** Identifier of the person or service that ran the action. */
    private String actorId;

    /** Gateway v3 role of the actor: ADMIN, GESTOR, PROFESSOR, STUDENT or MS. */
    private String actorRole;
}
