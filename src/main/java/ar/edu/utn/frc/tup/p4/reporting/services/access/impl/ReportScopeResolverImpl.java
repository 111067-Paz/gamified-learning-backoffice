package ar.edu.utn.frc.tup.p4.reporting.services.access.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

// Anti-comparison (HU12 CA4, D-06): a scope is always the whole platform
// (ADMIN only, never ranked by teacher) or exactly one course; there is no
// teacher dimension and a professor can never widen the scope, not even by
// asking for a course literally named like the ALL marker.
/**
 * Resolves the report scope from the Gateway roles and applies it to the
 * transaction, so the V20 policies back the 403 of a foreign course (#311).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportScopeResolverImpl implements ReportScopeResolver {

    /** Authority of the ADMIN role, as the Gateway filter builds it. */
    static final String ROLE_ADMIN = "ROLE_ADMIN";

    /** Authority of the PROFESSOR role. */
    static final String ROLE_PROFESSOR = "ROLE_PROFESSOR";

    /** Message of every denial; it never says whether the course exists. */
    static final String DENIED_MESSAGE = "The report is not available for this course";

    /** Membership of professors in courses, owned by T02. */
    private final TeacherMembershipPort teacherMembershipPort;

    /** Applies the resolved scope to the database transaction. */
    private final TenantContext tenantContext;

    /**
     * {@inheritDoc}
     */
    @Override
    public ReportScope resolve(String requestedCourseId) {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller == null || !caller.isAuthenticated()) {
            throw new AccessDeniedException(DENIED_MESSAGE);
        }
        String courseId = requestedCourseId == null ? "" : requestedCourseId.trim();
        if (TenantContext.ALL_COURSES.equalsIgnoreCase(courseId)) {
            log.warn("Caller {} asked for a course named like the platform scope marker", caller.getName());
            throw new AccessDeniedException(DENIED_MESSAGE);
        }
        ReportScope scope = scopeFor(caller, courseId);
        tenantContext.apply(scope);
        return scope;
    }

    /**
     * Decides the scope by role: ADMIN any, PROFESSOR only a course they teach.
     *
     * @param caller the authenticated caller
     * @param courseId requested course, empty for the platform
     * @return the scope the caller may read
     */
    private ReportScope scopeFor(Authentication caller, String courseId) {
        if (hasAuthority(caller, ROLE_ADMIN)) {
            return courseId.isEmpty() ? ReportScope.all() : ReportScope.ofCourse(courseId);
        }
        if (hasAuthority(caller, ROLE_PROFESSOR) && !courseId.isEmpty()
                && teacherMembershipPort.isMember(courseId, caller.getName())) {
            return ReportScope.ofCourse(courseId);
        }
        log.info("Report access denied to {} for course '{}'", caller.getName(), courseId);
        throw new AccessDeniedException(DENIED_MESSAGE);
    }

    /**
     * Tells whether the caller holds an authority.
     *
     * @param caller the authenticated caller
     * @param authority the authority, e.g. ROLE_ADMIN
     * @return true when present
     */
    private static boolean hasAuthority(Authentication caller, String authority) {
        return caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }
}
