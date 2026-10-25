package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertPageDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertQueryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertEvaluatorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Security and controller authorization tests for {@link AlertController}.
 * Verifies that alert queries and operations are restricted to the ADMIN role.
 */
@Tag("security")
@Tag("unit")
@SpringJUnitConfig(AlertControllerSecurityTest.TestConfig.class)
@DisplayName("Security tests for AlertController")
class AlertControllerSecurityTest {

    /**
     * Minimal test configuration enabling Spring method security.
     */
    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        AlertEvaluatorService alertEvaluatorService() {
            return Mockito.mock(AlertEvaluatorService.class);
        }

        @Bean
        AlertController alertController(final AlertEvaluatorService alertEvaluatorService) {
            return new AlertController(alertEvaluatorService);
        }
    }

    @Autowired
    private AlertController controller;

    @Autowired
    private AlertEvaluatorService alertEvaluatorService;

    @BeforeEach
    void resetMocks() {
        Mockito.reset(alertEvaluatorService);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(final String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "test-admin", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    @DisplayName("getAlerts: ADMIN is authorized")
    void getAlerts_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        when(alertEvaluatorService.getAlerts(AlertStatus.ACTIVE, "CS-101")).thenReturn(List.of());

        // WHEN
        final List<AlertResponseDto> response = controller.getAlerts(AlertStatus.ACTIVE, "CS-101");

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).getAlerts(AlertStatus.ACTIVE, "CS-101");
    }

    @Test
    @DisplayName("getAlerts: PROFESSOR is authorized")
    void getAlerts_professor_isAllowed() {
        // GIVEN
        authenticateAs("PROFESSOR");
        when(alertEvaluatorService.getAlerts(AlertStatus.ACTIVE, "CS-101")).thenReturn(List.of());

        // WHEN
        final List<AlertResponseDto> response = controller.getAlerts(AlertStatus.ACTIVE, "CS-101");

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).getAlerts(AlertStatus.ACTIVE, "CS-101");
    }

    @Test
    @DisplayName("getAlertsPage: ADMIN is authorized")
    void getAlertsPage_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        final AlertPageDto pageDto = AlertPageDto.builder().items(List.of()).build();
        final AlertQueryDto query = AlertQueryDto.builder()
                .status(AlertStatus.ACTIVE)
                .courseId("CS-101")
                .page(0)
                .size(10)
                .build();
        when(alertEvaluatorService.getAlertsPage(AlertStatus.ACTIVE, "CS-101", PageRequest.of(0, 10)))
                .thenReturn(pageDto);

        // WHEN
        final AlertPageDto response = controller.getAlertsPage(query);

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).getAlertsPage(AlertStatus.ACTIVE, "CS-101", PageRequest.of(0, 10));
    }

    @Test
    @DisplayName("getAlertsPage: PROFESSOR is authorized")
    void getAlertsPage_professor_isAllowed() {
        // GIVEN
        authenticateAs("PROFESSOR");
        final AlertPageDto pageDto = AlertPageDto.builder().items(List.of()).build();
        final AlertQueryDto query = AlertQueryDto.builder()
                .status(AlertStatus.ACTIVE)
                .courseId("CS-101")
                .page(0)
                .size(20)
                .build();
        when(alertEvaluatorService.getAlertsPage(AlertStatus.ACTIVE, "CS-101", PageRequest.of(0, 20)))
                .thenReturn(pageDto);

        // WHEN
        final AlertPageDto response = controller.getAlertsPage(query);

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).getAlertsPage(AlertStatus.ACTIVE, "CS-101", PageRequest.of(0, 20));
    }

    @Test
    @DisplayName("getAlertsPage: STUDENT is rejected with AccessDeniedException")
    void getAlertsPage_student_isDenied() {
        // GIVEN
        authenticateAs("STUDENT");
        final AlertQueryDto query = AlertQueryDto.builder()
                .status(AlertStatus.ACTIVE)
                .courseId("CS-101")
                .page(0)
                .size(10)
                .build();

        // WHEN
        final Executable action = () -> controller.getAlertsPage(query);

        // THEN
        assertThrows(AccessDeniedException.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }

    @Test
    @DisplayName("getAlerts: STUDENT is rejected with AccessDeniedException")
    void getAlerts_student_isDenied() {
        // GIVEN
        authenticateAs("STUDENT");

        // WHEN
        final Executable action =
                () -> controller.getAlerts(AlertStatus.ACTIVE, "CS-101");

        // THEN
        assertThrows(AccessDeniedException.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }

    @Test
    @DisplayName("evaluateThresholds: ADMIN is authorized")
    void evaluateThresholds_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        when(alertEvaluatorService.evaluateAll()).thenReturn(List.of());

        // WHEN
        final List<AlertResponseDto> response = controller.evaluateThresholds();

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).evaluateAll();
    }

    @Test
    @DisplayName("evaluateThresholds: PROFESSOR is rejected with AccessDeniedException")
    void evaluateThresholds_professor_isDenied() {
        // GIVEN
        authenticateAs("PROFESSOR");

        // WHEN
        final Executable action =
                () -> controller.evaluateThresholds();

        // THEN
        assertThrows(AccessDeniedException.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }

    @Test
    @DisplayName("resolveAlert: ADMIN is authorized")
    void resolveAlert_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        final UUID alertId = UUID.randomUUID();
        when(alertEvaluatorService.resolveAlert(alertId)).thenReturn(AlertResponseDto.builder().id(alertId).build());

        // WHEN
        final AlertResponseDto response = controller.resolveAlert(alertId);

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).resolveAlert(alertId);
    }

    @Test
    @DisplayName("resolveAlert: PROFESSOR is rejected with AccessDeniedException")
    void resolveAlert_professor_isDenied() {
        // GIVEN
        authenticateAs("PROFESSOR");
        final UUID alertId = UUID.randomUUID();

        // WHEN
        final Executable action =
                () -> controller.resolveAlert(alertId);

        // THEN
        assertThrows(AccessDeniedException.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }

    @Test
    @DisplayName("resolveAlert: STUDENT is rejected with AccessDeniedException")
    void resolveAlert_student_isDenied() {
        // GIVEN
        authenticateAs("STUDENT");
        final UUID alertId = UUID.randomUUID();

        // WHEN
        final Executable action =
                () -> controller.resolveAlert(alertId);

        // THEN
        assertThrows(AccessDeniedException.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }

    @Test
    @DisplayName("resolveAlert: anonymous caller is rejected")
    void resolveAlert_anonymous_isDenied() {
        // GIVEN
        SecurityContextHolder.clearContext();
        final UUID alertId = UUID.randomUUID();

        // WHEN
        final Executable action =
                () -> controller.resolveAlert(alertId);

        // THEN
        assertThrows(Exception.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }

    @Test
    @DisplayName("notifyAlert: ADMIN is authorized")
    void notifyAlert_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        final UUID alertId = UUID.randomUUID();
        when(alertEvaluatorService.notifyAlert(Mockito.eq(alertId), Mockito.any()))
                .thenReturn(AlertResponseDto.builder().id(alertId).build());

        // WHEN
        final AlertResponseDto response = controller.notifyAlert(alertId, null);

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).notifyAlert(Mockito.eq(alertId), Mockito.isNull());
    }

    @Test
    @DisplayName("notifyAlert: PROFESSOR is authorized")
    void notifyAlert_professor_isAllowed() {
        // GIVEN
        authenticateAs("PROFESSOR");
        final UUID alertId = UUID.randomUUID();
        when(alertEvaluatorService.notifyAlert(Mockito.eq(alertId), Mockito.any()))
                .thenReturn(AlertResponseDto.builder().id(alertId).build());

        // WHEN
        final AlertResponseDto response = controller.notifyAlert(alertId, null);

        // THEN
        assertNotNull(response);
        verify(alertEvaluatorService).notifyAlert(Mockito.eq(alertId), Mockito.isNull());
    }

    @Test
    @DisplayName("notifyAlert: STUDENT is rejected with AccessDeniedException")
    void notifyAlert_student_isDenied() {
        // GIVEN
        authenticateAs("STUDENT");
        final UUID alertId = UUID.randomUUID();

        // WHEN
        final Executable action = () -> controller.notifyAlert(alertId, null);

        // THEN
        assertThrows(AccessDeniedException.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }

    @Test
    @DisplayName("notifyAlert: anonymous caller is rejected")
    void notifyAlert_anonymous_isDenied() {
        // GIVEN
        SecurityContextHolder.clearContext();
        final UUID alertId = UUID.randomUUID();

        // WHEN
        final Executable action = () -> controller.notifyAlert(alertId, null);

        // THEN
        assertThrows(Exception.class, action);
        verifyNoInteractions(alertEvaluatorService);
    }
}
