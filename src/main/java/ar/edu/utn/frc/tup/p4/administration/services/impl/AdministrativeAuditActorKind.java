package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorKind;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.regex.Pattern;

/** Classifies local audit actors without changing the Kafka identity contract. */
final class AdministrativeAuditActorKind {

    /** Legacy markers used by background administrative actions. */
    private static final Pattern SYSTEM_ACTOR = Pattern.compile("^SYSTEM(_[A-Z0-9_]+)?$");

    /** Gateway principal type identifying a service rather than a person. */
    private static final String SERVICE_PRINCIPAL = "service";

    /** Prevents instantiation of the call-site identity policy. */
    private AdministrativeAuditActorKind() {
    }

    /** Resolves explicit service context, then the legacy actor convention.
     * @param actorId identifier used by the existing Kafka publication
     * @return origin of this administrative action
     */
    static AuditActorKind resolve(String actorId) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                && SERVICE_PRINCIPAL.equalsIgnoreCase(attributes.getRequest()
                        .getHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE))) {
            return AuditActorKind.SERVICE;
        }
        if (actorId != null && SYSTEM_ACTOR.matcher(actorId.trim()).matches()) {
            return AuditActorKind.SYSTEM;
        }
        return AuditActorKind.fromActorId(actorId);
    }
}
