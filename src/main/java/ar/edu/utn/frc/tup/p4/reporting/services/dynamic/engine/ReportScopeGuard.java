package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Resolves the scope of a dynamic report (US-15) before anything is read.
 * It delegates to the shared {@link ReportScopeResolver}; while the context
 * has none it fails closed: only ADMIN operates, anyone else gets a 403.
 */
@Component
@RequiredArgsConstructor
public class ReportScopeGuard {

    /** Authority the Gateway filter gives to platform administrators. */
    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

    /** Shared resolver of the report scope, when the context has one. */
    private final ObjectProvider<ReportScopeResolver> resolvers;

    /**
     * Resolves the data the caller may read; a denial answers 403.
     *
     * @param requestedCourseId course asked for, or null for the platform
     * @return the scope the report may read
     */
    public ReportScope resolve(String requestedCourseId) {
        ReportScopeResolver resolver = resolvers.getIfAvailable();
        if (resolver != null) {
            return resolver.resolve(requestedCourseId);
        }
        boolean admin = authentication().getAuthorities().stream()
                .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
        if (!admin) {
            throw new AccessDeniedException("The report scope cannot be resolved yet: only ADMIN may run reports");
        }
        return requestedCourseId == null ? ReportScope.all() : ReportScope.ofCourse(requestedCourseId);
    }

    /**
     * Gives the id of the caller, e.g. to find the templates it owns.
     *
     * @return the user id the Gateway authenticated
     */
    public String callerId() {
        return authentication().getName();
    }

    private static Authentication authentication() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("There is no authenticated caller");
        }
        return authentication;
    }
}
