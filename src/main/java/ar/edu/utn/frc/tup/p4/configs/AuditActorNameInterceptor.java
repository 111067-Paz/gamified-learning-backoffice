package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorContext;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditActorNameLookup;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;
import java.util.Set;

/**
 * Calls the users directory once per person mutating request under the private
 * path, including unaudited requests. If reporting.export.names-enabled=false,
 * no call is made and actor_name stays null. When enabled, the
 * users.directory.by-ids service scope is required.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditActorNameInterceptor implements HandlerInterceptor {

    /** Methods that can mutate administrative state. */
    private static final Set<String> MUTATING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    /** Gateway discriminator for a person. */
    private static final String PERSON_TYPE = "user";
    /** Existing bounded, organization-scoped directory adapter. */
    private final AuditActorNameLookup lookup;
    /** Request-local result consumed by the recorder. */
    private final AuditActorContext context;

    @Override
    public final boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        context.clear();
        String actorId = request.getHeader(GatewayAuthenticationFilter.HEADER_USER_ID);
        String principalType = request.getHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE);
        if (!MUTATING_METHODS.contains(request.getMethod()) || !StringUtils.hasText(principalType)
                || !PERSON_TYPE.equalsIgnoreCase(principalType.trim()) || !StringUtils.hasText(actorId)) {
            return true;
        }
        try {
            String normalizedId = actorId.trim();
            String name = lookup.namesOf(List.of(normalizedId), OrganizationContext.currentOrganizationId().orElse(null))
                    .get(normalizedId);
            context.set(normalizedId, name);
        } catch (RuntimeException exception) {
            // Exception messages and stack traces may contain personal data.
            log.warn("Audit actor name lookup unavailable; continuing without a name");
        }
        return true;
    }

    @Override
    public final void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                      Exception ex) {
        context.clear();
    }
}
