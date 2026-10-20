package ar.edu.utn.frc.tup.p4.configs.security;

import ar.edu.utn.frc.tup.p4.authz.AuthzIdentity;
import ar.edu.utn.frc.tup.p4.authz.AuthzProperties;
import ar.edu.utn.frc.tup.p4.authz.PermissionDeniedException;
import ar.edu.utn.frc.tup.p4.authz.PermissionEvaluator;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Decides who reads parameters. One route serves two kinds of caller, so a single
 * permission code is not enough: a person of an organization needs
 * {@code backoffice.parameters.read} and an account without organization needs
 * {@code backoffice.global-parameters.read}. Another microservice (role MS) keeps
 * the scope check, because the starter leaves service credentials to the host.
 * Used from {@code @PreAuthorize("@parameterReadAuthorization.allowed()")}.
 */
@Component("parameterReadAuthorization")
@RequiredArgsConstructor
public class ParameterReadAuthorization {

    /** Legacy decision kept while the mode is off or shadow. */
    private static final String[] LEGACY_ROLES = {"ADMIN", "PROFESSOR"};

    /** Authority that marks a service credential. */
    private static final String SERVICE_ROLE = "ROLE_MS";

    /** Scope of the platform for reading parameters. */
    private static final String READ_SCOPE = "backoffice.parameters.read";

    /** Scope kept while callers migrate. */
    private static final String LEGACY_READ_SCOPE = "SCOPE_READ_PARAMS";

    /** Evaluates the permission of the person behind the request. */
    private final PermissionEvaluator permissionEvaluator;

    /** Header names the starter reads the identity from. */
    private final AuthzProperties authzProperties;

    /**
     * Tells whether the current caller may read parameters.
     *
     * @return true when the caller holds the permission that matches its account type
     *         or is a service with the read scope
     */
    public boolean allowed() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && hasAuthority(authentication, SERVICE_ROLE)) {
            return hasAuthority(authentication, READ_SCOPE) || hasAuthority(authentication, LEGACY_READ_SCOPE);
        }
        AuthzIdentity identity = AuthzIdentity.current(authzProperties.getHeaders());
        String permission = identity.organizationId() == null
                ? BackofficePermissions.GLOBAL_PARAMETERS_READ
                : BackofficePermissions.PARAMETERS_READ;
        try {
            permissionEvaluator.require(identity, permission, LEGACY_ROLES);
            return true;
        } catch (PermissionDeniedException denied) {
            return false;
        }
    }

    private static boolean hasAuthority(Authentication authentication, String authority) {
        return authentication.getAuthorities().stream()
                .anyMatch(granted -> authority.equals(granted.getAuthority()));
    }
}
