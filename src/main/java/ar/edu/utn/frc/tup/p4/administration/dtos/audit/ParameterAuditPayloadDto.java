package ar.edu.utn.frc.tup.p4.administration.dtos.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Payload DTO representing a parameter change audit record sent to Tema 01.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParameterAuditPayloadDto {

    /**
     * Action performed, typically "UPDATE".
     */
    private String action;

    /**
     * Target entity name, typically "GlobalParameter".
     */
    private String target;

    /**
     * Target parameter key, e.g. "xp_base_dificultad" or "PAR-01".
     */
    private String targetKey;

    /**
     * Previous parameter value before the mutation.
     */
    private Object oldValue;

    /**
     * New parameter value applied.
     */
    private Object newValue;

    /**
     * New version number of the parameter.
     */
    private Integer version;

    /**
     * Identifier of the actor/user who executed the change.
     */
    private String actorId;

    /**
     * Security role of the actor at mutation time, e.g. "ADMIN".
     */
    private String actorRole;

    /**
     * IP address of the client that originated the request.
     */
    private String clientIp;
}
