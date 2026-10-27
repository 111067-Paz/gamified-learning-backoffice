package ar.edu.utn.frc.tup.p4.reporting.controllers.panel;

import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.PlatformTeacherPanelService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests that PlatformTeacherPanelController enforces @PreAuthorize(SecurityExpressions.ADMIN):
 * the panel of every course is for the administrator only, never for a professor.
 */
@Tag("security")
@Tag("unit")
@SpringJUnitConfig(PlatformTeacherPanelControllerSecurityTest.TestConfig.class)
class PlatformTeacherPanelControllerSecurityTest {

    /**
     * Minimal test configuration enabling Spring method security.
     */
    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        PlatformTeacherPanelService platformTeacherPanelService() {
            return Mockito.mock(PlatformTeacherPanelService.class);
        }

        @Bean
        PlatformTeacherPanelController platformTeacherPanelController(
                PlatformTeacherPanelService platformTeacherPanelService) {
            return new PlatformTeacherPanelController(platformTeacherPanelService);
        }
    }

    @Autowired
    private PlatformTeacherPanelController controller;

    @Autowired
    private PlatformTeacherPanelService platformTeacherPanelService;

    @BeforeEach
    void resetMocks() {
        Mockito.reset(platformTeacherPanelService);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "user-1", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    @DisplayName("getPlatformTeacherPanel - Given an ADMIN, then reads the panel of the platform")
    void getPlatformTeacherPanel_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        when(platformTeacherPanelService.getPlatformPanel()).thenReturn(TeacherPanelResponseDto.builder().build());

        // WHEN
        ResponseEntity<TeacherPanelResponseDto> response = controller.getPlatformTeacherPanel();

        // THEN
        assertNotNull(response);
        verify(platformTeacherPanelService).getPlatformPanel();
    }

    @Test
    @DisplayName("getPlatformTeacherPanel - Given a PROFESSOR, then is denied: a professor only sees own courses")
    void getPlatformTeacherPanel_professor_isDenied() {
        // GIVEN
        authenticateAs("PROFESSOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.getPlatformTeacherPanel());
        verifyNoInteractions(platformTeacherPanelService);
    }

    @Test
    @DisplayName("getPlatformTeacherPanel - Given a STUDENT, then is denied")
    void getPlatformTeacherPanel_student_isDenied() {
        // GIVEN
        authenticateAs("STUDENT");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.getPlatformTeacherPanel());
        verifyNoInteractions(platformTeacherPanelService);
    }

    @Test
    @DisplayName("getPlatformTeacherPanel - Given no authentication, then is rejected")
    void getPlatformTeacherPanel_unauthenticated_isRejected() {
        // WHEN / THEN
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> controller.getPlatformTeacherPanel());
        verifyNoInteractions(platformTeacherPanelService);
    }
}
