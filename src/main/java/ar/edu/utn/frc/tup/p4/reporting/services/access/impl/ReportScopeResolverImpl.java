package ar.edu.utn.frc.tup.p4.reporting.services.access.impl;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.authz.AuthzIdentity;
import ar.edu.utn.frc.tup.p4.authz.AuthzProperties;
import ar.edu.utn.frc.tup.p4.authz.PermissionDeniedException;
import ar.edu.utn.frc.tup.p4.authz.PermissionEvaluator;
import ar.edu.utn.frc.tup.p4.configs.security.BackofficePermissions;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import ar.edu.utn.frc.tup.p4.reporting.repositories.CourseOrganizationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

/** Resolves report scope from the report permission, Gateway roles and organization context. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportScopeResolverImpl implements ReportScopeResolver {

    /** Authority of the ADMIN role, as the Gateway filter builds it. */
    static final String ROLE_ADMIN = "ROLE_ADMIN";

    /** Authority of the GESTOR role, which has organization-wide report access. */
    static final String ROLE_GESTOR = "ROLE_GESTOR";

    /** Authority of the PROFESSOR role. */
    static final String ROLE_PROFESSOR = "ROLE_PROFESSOR";

    /** Legacy roles accepted while report permissions are being adopted. */
    private static final String[] LEGACY_REPORT_ROLES = {"ADMIN", "GESTOR", "PROFESSOR"};

    /** Message of every denial; it never says whether the course exists. */
    static final String DENIED_MESSAGE = "The report is not available for this course";

    /** Membership of professors in courses, owned by T02. */
    private final TeacherMembershipPort teacherMembershipPort;

    /** Applies the resolved scope to the database transaction. */
    private final TenantContext tenantContext;

    /** Ownership associations learned from trusted Courses events. */
    private final CourseOrganizationRepository courseOrganizationRepository;

    /** Checks the current person's effective report permission. */
    private final PermissionEvaluator permissionEvaluator;

    /** Trusted Gateway header names used to construct the authorization identity. */
    private final AuthzProperties authzProperties;

    /**
     * {@inheritDoc}
     */
    @Override
    public ReportScope resolve(String requestedCourseId) {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller == null || !caller.isAuthenticated()) {
            throw new AccessDeniedException(DENIED_MESSAGE);
        }
        requireReportPermission();
        String courseId = requestedCourseId == null ? "" : requestedCourseId.trim();
        if (TenantContext.ALL_COURSES.equalsIgnoreCase(courseId)) {
            log.warn("Caller {} asked for a course named like the platform scope marker", caller.getName());
            throw new AccessDeniedException(DENIED_MESSAGE);
        }
        Optional<UUID> organizationId = OrganizationContext.currentOrganizationId();
        ReportScope scope = scopeFor(caller, courseId, organizationId);
        tenantContext.apply(scope);
        return scope;
    }

    /**
     * Decides the scope by role and trusted organization context.
     *
     * @param caller the authenticated caller
     * @param courseId requested course, empty for the platform
     * @param organizationId trusted organization scope
     * @return the scope the caller may read
     */
    private ReportScope scopeFor(Authentication caller, String courseId, Optional<UUID> organizationId) {
        if (hasAuthority(caller, ROLE_ADMIN) || hasAuthority(caller, ROLE_GESTOR)) {
            if (organizationId.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
            }
            UUID orgId = organizationId.get();
            if (courseId.isEmpty()) {
                return ReportScope.forOrganization(orgId);
            }
            requireCourseOrganization(courseId, orgId);
            return ReportScope.forCourse(courseId, orgId);
        }
        if (hasAuthority(caller, ROLE_PROFESSOR) && !courseId.isEmpty() && organizationId.isPresent()) {
            UUID orgId = organizationId.get();
            requireCourseOrganization(courseId, orgId);
            if (teacherMembershipPort.isMember(courseId, caller.getName(), orgId.toString())) {
                return ReportScope.forCourse(courseId, orgId);
            }
        }
        return denied(caller, courseId);
    }

    private void requireReportPermission() {
        AuthzIdentity identity = AuthzIdentity.current(authzProperties.getHeaders());
        try {
            permissionEvaluator.require(identity, BackofficePermissions.REPORTS_READ, LEGACY_REPORT_ROLES);
        } catch (PermissionDeniedException denied) {
            throw new AccessDeniedException(DENIED_MESSAGE);
        }
    }

    private void requireCourseOrganization(String courseId, UUID organizationId) {
        boolean belongsToOrganization = courseOrganizationRepository.findById(courseId)
                .map(course -> organizationId.equals(course.getOrganizationId()))
                .orElse(false);
        if (!belongsToOrganization) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
        }
    }

    private ReportScope denied(Authentication caller, String courseId) {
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
