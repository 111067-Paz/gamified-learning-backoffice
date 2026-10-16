package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.settings.UpdateSystemSettingRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.SystemSettingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests the role rules of {@link SystemSettingController} (@PreAuthorize) over a minimal
 * context with method security enabled only for the test.
 */
@Tag("security")
@SpringJUnitConfig(SystemSettingControllerSecurityTest.TestConfig.class)
class SystemSettingControllerSecurityTest {

    /**
     * Minimal context: method security, the controller and a mocked port.
     */
    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        /**
         * Mocked use case port.
         * @return the mock
         */
        @Bean
        SystemSettingService systemSettingService() {
            return Mockito.mock(SystemSettingService.class);
        }

        /**
         * Controller under test.
         * @param systemSettingService the mocked port
         * @return the controller
         */
        @Bean
        SystemSettingController systemSettingController(SystemSettingService systemSettingService) {
            return new SystemSettingController(systemSettingService);
        }
    }

    /** Controller proxied with method security. */
    @Autowired
    private SystemSettingController controller;

    /** Mocked use case port. */
    @Autowired
    private SystemSettingService systemSettingService;

    /** Resets the mock before each test. */
    @BeforeEach
    void resetMock() {
        Mockito.reset(systemSettingService);
    }

    /** Clears the security context after each test. */
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticateAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "usr-1", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private static UpdateSystemSettingRequestDto body() {
        return new UpdateSystemSettingRequestDto("yyyy-MM-dd");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ADMIN", "PROFESSOR", "STUDENT", "GESTOR", "MS"})
    @DisplayName("GET is open to any authenticated role")
    void findAll_anyAuthenticatedRole_isAllowed(String role) {
        // GIVEN
        authenticateAs(role);

        // WHEN
        controller.findAll();

        // THEN
        verify(systemSettingService).findAll();
    }

    @Test
    @DisplayName("GET without authentication is rejected")
    void findAll_anonymous_isRejected() {
        // WHEN / THEN
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> controller.findAll());
        verifyNoInteractions(systemSettingService);
    }

    @Test
    @DisplayName("PUT is allowed to ADMIN")
    void update_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");

        // WHEN
        controller.update("SYS-03", "admin-1", body());

        // THEN
        verify(systemSettingService).update("SYS-03", "yyyy-MM-dd", "admin-1");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"PROFESSOR", "STUDENT", "GESTOR", "MS"})
    @DisplayName("PUT is forbidden to any role but ADMIN")
    void update_nonAdmin_isForbidden(String role) {
        // GIVEN
        authenticateAs(role);

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.update("SYS-03", "usr-1", body()));
        verifyNoInteractions(systemSettingService);
    }
}
