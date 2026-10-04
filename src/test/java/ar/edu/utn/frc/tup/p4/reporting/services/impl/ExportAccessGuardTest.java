package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("unit")
@DisplayName("Unit tests for ExportAccessGuard")
class ExportAccessGuardTest {

    private final ExportAccessGuard guard = new ExportAccessGuard();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static Authentication caller(String userId, String authority) {
        return new UsernamePasswordAuthenticationToken(userId, null, List.of(new SimpleGrantedAuthority(authority)));
    }

    @Test
    @DisplayName("currentCaller returns the authenticated caller of the request")
    void currentCaller_authenticated_returnsIt() {
        // GIVEN
        Authentication professor = caller("usr-1", "ROLE_PROFESSOR");
        SecurityContextHolder.getContext().setAuthentication(professor);

        // WHEN
        Authentication result = guard.currentCaller();

        // THEN
        assertSame(professor, result);
    }

    @Test
    @DisplayName("currentCaller without authentication throws AccessDeniedException")
    void currentCaller_noAuthentication_throwsAccessDenied() {
        // GIVEN
        SecurityContextHolder.clearContext();

        // WHEN
        Executable action = guard::currentCaller;

        // THEN
        assertThrows(AccessDeniedException.class, action);
    }

    @Test
    @DisplayName("currentCaller with an unauthenticated token throws AccessDeniedException")
    void currentCaller_unauthenticatedToken_throwsAccessDenied() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated("usr-1", null));

        // WHEN
        Executable action = guard::currentCaller;

        // THEN
        assertThrows(AccessDeniedException.class, action);
    }

    @Test
    @DisplayName("isAdmin accepts ADMIN with and without the ROLE_ prefix")
    void isAdmin_adminAuthority_returnsTrue() {
        // GIVEN
        Authentication prefixed = caller("usr-1", "ROLE_ADMIN");
        Authentication plain = caller("usr-2", "ADMIN");

        // WHEN
        boolean prefixedIsAdmin = guard.isAdmin(prefixed);
        boolean plainIsAdmin = guard.isAdmin(plain);

        // THEN
        assertTrue(prefixedIsAdmin);
        assertTrue(plainIsAdmin);
    }

    @Test
    @DisplayName("isAdmin is false for a professor and for no caller")
    void isAdmin_professorOrNull_returnsFalse() {
        // GIVEN
        Authentication professor = caller("usr-1", "ROLE_PROFESSOR");

        // WHEN
        boolean professorIsAdmin = guard.isAdmin(professor);
        boolean nobodyIsAdmin = guard.isAdmin(null);

        // THEN
        assertFalse(professorIsAdmin);
        assertFalse(nobodyIsAdmin);
    }

    @Test
    @DisplayName("checkJobAccess lets the requester of the job through")
    void checkJobAccess_requester_passes() {
        // GIVEN
        Authentication professor = caller("usr-1", "ROLE_PROFESSOR");

        // WHEN
        Executable action = () -> guard.checkJobAccess("usr-1", professor);

        // THEN
        assertDoesNotThrow(action);
    }

    @Test
    @DisplayName("checkJobAccess lets an ADMIN access any job")
    void checkJobAccess_admin_passes() {
        // GIVEN
        Authentication admin = caller("usr-admin", "ROLE_ADMIN");

        // WHEN
        Executable action = () -> guard.checkJobAccess("usr-1", admin);

        // THEN
        assertDoesNotThrow(action);
    }

    @Test
    @DisplayName("checkJobAccess rejects a professor asking for another user's job")
    void checkJobAccess_otherProfessor_throwsAccessDenied() {
        // GIVEN
        Authentication otherProfessor = caller("usr-2", "ROLE_PROFESSOR");

        // WHEN
        Executable action = () -> guard.checkJobAccess("usr-1", otherProfessor);

        // THEN
        assertThrows(AccessDeniedException.class, action);
    }
}
