package ar.edu.utn.frc.tup.p4.administration.dtos.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Administrative action audited on identity.audit (S2 2.3). The fields mirror
 * the PARAMETER_CHANGED payload already published there; T01 owns the schema.
 * Never put a secret (API key, token, password) in oldValue or newValue.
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

    /** Value before the action, when it applies. */
    private Object oldValue;

    /** Value after the action, when it applies. */
    private Object newValue;

    /** Identifier of the person or service that ran the action. */
    private String actorId;

    /** Role of the actor when the action ran, for example ADMIN. */
    private String actorRole;
}
