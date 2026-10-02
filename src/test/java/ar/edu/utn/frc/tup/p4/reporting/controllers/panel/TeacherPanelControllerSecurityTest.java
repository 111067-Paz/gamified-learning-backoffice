package ar.edu.utn.frc.tup.p4.reporting.controllers.panel;

import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.TeacherPanelService;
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
 * Tests that TeacherPanelController enforces @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR),
 * allowing ADMIN and PROFESSOR while rejecting STUDENT or unauthenticated users.
 */
@Tag("security")
@Tag("unit")
@SpringJUnitConfig(TeacherPanelControllerSecurityTest.TestConfig.class)
class TeacherPanelControllerSecurityTest {

    private static final String COURSE_ID = "CS-101";

    /**
     * Minimal test configuration enabling Spring method security.
     */
    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        TeacherPanelService teacherPanelService() {
            return Mockito.mock(TeacherPanelService.class);
        }

        @Bean
        TeacherPanelController teacherPanelController(TeacherPanelService teacherPanelService) {
            return new TeacherPanelController(teacherPanelService);
        }
    }

    @Autowired
    private TeacherPanelController controller;

    @Autowired
    private TeacherPanelService teacherPanelService;

    @BeforeEach
    void resetMocks() {
        Mockito.reset(teacherPanelService);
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
    @DisplayName("ADMIN puede consultar el panel docente")
    void getTeacherPanel_admin_isAllowed() {
        authenticateAs("ADMIN");
        when(teacherPanelService.getTeacherPanel(COURSE_ID))
                .thenReturn(TeacherPanelResponseDto.builder().courseId(COURSE_ID).build());

        ResponseEntity<TeacherPanelResponseDto> response = controller.getTeacherPanel(COURSE_ID);

        assertNotNull(response);
        verify(teacherPanelService).getTeacherPanel(COURSE_ID);
    }

    @Test
    @DisplayName("PROFESSOR puede consultar el panel docente")
    void getTeacherPanel_professor_isAllowed() {
        authenticateAs("PROFESSOR");
        when(teacherPanelService.getTeacherPanel(COURSE_ID))
                .thenReturn(TeacherPanelResponseDto.builder().courseId(COURSE_ID).build());

        ResponseEntity<TeacherPanelResponseDto> response = controller.getTeacherPanel(COURSE_ID);

        assertNotNull(response);
        verify(teacherPanelService).getTeacherPanel(COURSE_ID);
    }

    @Test
    @DisplayName("STUDENT es rechazado con 403 AccessDeniedException")
    void getTeacherPanel_student_isDenied() {
        authenticateAs("STUDENT");

        assertThrows(AccessDeniedException.class, () -> controller.getTeacherPanel(COURSE_ID));
        verifyNoInteractions(teacherPanelService);
    }

    @Test
    @DisplayName("Usuario anonimo no autenticado es rechazado")
    void getTeacherPanel_anonymous_isDenied() {
        SecurityContextHolder.clearContext();

        assertThrows(Exception.class, () -> controller.getTeacherPanel(COURSE_ID));
        verifyNoInteractions(teacherPanelService);
    }
}
