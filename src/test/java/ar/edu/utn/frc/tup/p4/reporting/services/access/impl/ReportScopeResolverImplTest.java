package ar.edu.utn.frc.tup.p4.reporting.services.access.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the report scope resolution by role (#311, HU12 CA1/CA3/CA4).
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
class ReportScopeResolverImplTest {

    private static final String COURSE_A = "CURS-2W2";
    private static final String TEACHER = "prof-1";

    @Mock
    private TeacherMembershipPort teacherMembershipPort;

    @Mock
    private TenantContext tenantContext;

    private ReportScopeResolverImpl resolver;

    @BeforeEach
    void setUp() {
        resolver = new ReportScopeResolverImpl(teacherMembershipPort, tenantContext);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static void signIn(String userId, String... roles) {
        List<SimpleGrantedAuthority> authorities = Arrays.stream(roles)
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(userId, null, authorities));
    }

    @Test
    @DisplayName("ADMIN without a course gets the platform scope, applied to the transaction")
    void resolve_adminWithoutCourse_returnsAllAndAppliesIt() {
        // GIVEN
        signIn("admin-1", "ADMIN");

        // WHEN
        ReportScope scope = resolver.resolve(null);

        // THEN
        assertEquals(ReportScope.all(), scope);
        verify(tenantContext).apply(ReportScope.all());
        verifyNoInteractions(teacherMembershipPort);
    }

    @Test
    @DisplayName("ADMIN asking for a course gets that course only, trimmed")
    void resolve_adminWithCourse_returnsThatCourse() {
        // GIVEN
        signIn("admin-1", "ADMIN");

        // WHEN
        ReportScope scope = resolver.resolve("  " + COURSE_A + " ");

        // THEN
        assertEquals(ReportScope.ofCourse(COURSE_A), scope);
        verify(tenantContext).apply(ReportScope.ofCourse(COURSE_A));
    }

    @Test
    @DisplayName("A professor of the course gets that course only (CA1)")
    void resolve_professorMember_returnsTheCourse() {
        // GIVEN
        signIn(TEACHER, "PROFESSOR");
        when(teacherMembershipPort.isMember(COURSE_A, TEACHER)).thenReturn(true);

        // WHEN
        ReportScope scope = resolver.resolve(COURSE_A);

        // THEN
        assertEquals(ReportScope.ofCourse(COURSE_A), scope);
        verify(tenantContext).apply(ReportScope.ofCourse(COURSE_A));
    }

    @Test
    @DisplayName("A professor asking for a foreign course gets 403 and no scope is applied (CA3)")
    void resolve_professorNotMember_throwsAccessDenied() {
        // GIVEN
        signIn(TEACHER, "PROFESSOR");
        when(teacherMembershipPort.isMember("CURS-2W3", TEACHER)).thenReturn(false);

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> resolver.resolve("CURS-2W3"));
        verify(tenantContext, never()).apply(any());
    }

    @Test
    @DisplayName("A professor never gets the platform scope: asking without a course is 403 (CA4)")
    void resolve_professorWithoutCourse_throwsAccessDenied() {
        // GIVEN
        signIn(TEACHER, "PROFESSOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> resolver.resolve(" "));
        verifyNoInteractions(teacherMembershipPort, tenantContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALL", "all", " All "})
    @DisplayName("Nobody can ask for a course named like the ALL marker, not even ADMIN")
    void resolve_courseNamedLikeAllMarker_throwsAccessDenied(String requested) {
        // GIVEN
        signIn("admin-1", "ADMIN", "PROFESSOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> resolver.resolve(requested));
        verifyNoInteractions(teacherMembershipPort, tenantContext);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STUDENT", "GESTOR", "MS"})
    @DisplayName("Any role other than ADMIN or PROFESSOR gets 403")
    void resolve_otherRoles_throwsAccessDenied(String role) {
        // GIVEN
        signIn("someone", role);

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> resolver.resolve(COURSE_A));
        verify(teacherMembershipPort, never()).isMember(anyString(), anyString());
        verify(tenantContext, never()).apply(any());
    }

    @Test
    @DisplayName("Without an authenticated caller the report is denied")
    void resolve_noAuthentication_throwsAccessDenied() {
        // GIVEN: empty security context

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> resolver.resolve(COURSE_A));
        verifyNoInteractions(teacherMembershipPort, tenantContext);
    }

    @Test
    @DisplayName("An unauthenticated token is denied")
    void resolve_unauthenticatedToken_throwsAccessDenied() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated(TEACHER, null));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> resolver.resolve(COURSE_A));
        verifyNoInteractions(teacherMembershipPort, tenantContext);
    }
}
