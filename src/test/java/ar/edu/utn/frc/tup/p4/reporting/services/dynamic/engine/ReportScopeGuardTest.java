package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class ReportScopeGuardTest {

    @Mock
    private ObjectProvider<ReportScopeResolver> resolvers;

    @Mock
    private ReportScopeResolver resolver;

    @InjectMocks
    private ReportScopeGuard guard;

    private static void authenticate(String userId, String authority) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(userId,
                null, List.of(new SimpleGrantedAuthority(authority))));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("resolve - with a resolver in the context its answer is the scope, whatever the role")
    void resolve_resolverAvailable_delegates() {
        // GIVEN
        authenticate("prof-1", "ROLE_PROFESSOR");
        when(resolvers.getIfAvailable()).thenReturn(resolver);
        when(resolver.resolve("c-1")).thenReturn(ReportScope.ofCourse("c-1"));

        // WHEN
        ReportScope scope = guard.resolve("c-1");

        // THEN
        assertEquals(ReportScope.ofCourse("c-1"), scope);
    }

    @Test
    @DisplayName("resolve - the 403 of the resolver reaches the caller untouched")
    void resolve_resolverDenies_propagatesAccessDenied() {
        // GIVEN
        when(resolvers.getIfAvailable()).thenReturn(resolver);
        when(resolver.resolve("c-other")).thenThrow(new AccessDeniedException("Not a course of the caller"));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> guard.resolve("c-other"));
    }

    @Test
    @DisplayName("resolve - without resolver an ADMIN still operates: the platform or one course")
    void resolve_noResolverAndAdmin_buildsTheScopeAsked() {
        // GIVEN
        authenticate("admin-1", "ROLE_ADMIN");

        // WHEN
        ReportScope platform = guard.resolve(null);
        ReportScope course = guard.resolve("c-1");

        // THEN
        assertEquals(ReportScope.all(), platform);
        assertEquals(ReportScope.ofCourse("c-1"), course);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_PROFESSOR", "ROLE_STUDENT", "ROLE_MS", "ADMIN", "backoffice.parameters.read"})
    @DisplayName("resolve - without resolver anyone who is not ADMIN is denied (fail closed)")
    void resolve_noResolverAndNotAdmin_throwsAccessDenied(String authority) {
        // GIVEN
        authenticate("user-1", authority);

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> guard.resolve("c-1"));
    }

    @Test
    @DisplayName("resolve and callerId - without authentication nothing is answered")
    void resolve_noAuthentication_throwsAccessDenied() {
        // GIVEN no authentication in the security context

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> guard.resolve(null));
        assertThrows(AccessDeniedException.class, () -> guard.callerId());
    }

    @Test
    @DisplayName("callerId - the caller is the user the Gateway authenticated")
    void callerId_authenticatedUser_returnsItsId() {
        // GIVEN
        authenticate("prof-7", "ROLE_PROFESSOR");

        // WHEN
        String callerId = guard.callerId();

        // THEN
        assertEquals("prof-7", callerId);
    }
}
