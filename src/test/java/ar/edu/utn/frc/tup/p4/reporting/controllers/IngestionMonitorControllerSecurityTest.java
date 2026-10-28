package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionFailureQueryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionHistoryQueryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionPeriodQueryDto;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionMonitorQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests that the endpoints of the ingestion monitor are ADMIN only, over a
 * minimal context with method security, as IngestionReportControllerSecurityTest does.
 */
@SpringJUnitConfig(IngestionMonitorControllerSecurityTest.TestConfig.class)
class IngestionMonitorControllerSecurityTest {

    /**
     * Minimal context: method security, the controller and its mocked port.
     */
    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        IngestionMonitorQuery ingestionMonitorQuery() {
            return Mockito.mock(IngestionMonitorQuery.class);
        }

        @Bean
        IngestionMonitorController ingestionMonitorController(IngestionMonitorQuery ingestionMonitorQuery) {
            return new IngestionMonitorController(ingestionMonitorQuery);
        }
    }

    @Autowired
    private IngestionMonitorController controller;

    @Autowired
    private IngestionMonitorQuery ingestionMonitorQuery;

    @BeforeEach
    void resetMocks() {
        Mockito.reset(ingestionMonitorQuery);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "usr-1", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    @DisplayName("ADMIN reads the overview, the failures, the history and an event")
    void endpoints_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        UUID id = UUID.randomUUID();

        // WHEN
        controller.overview(new IngestionPeriodQueryDto());
        controller.failures(new IngestionFailureQueryDto());
        controller.history(new IngestionHistoryQueryDto());
        controller.event(id);

        // THEN
        verify(ingestionMonitorQuery).overview(any());
        verify(ingestionMonitorQuery).failures(any());
        verify(ingestionMonitorQuery).history(any());
        verify(ingestionMonitorQuery).event(id);
    }

    @Test
    @DisplayName("PROFESSOR cannot read any endpoint of the monitor")
    void endpoints_professor_isDenied() {
        // GIVEN
        authenticateAs("PROFESSOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.overview(new IngestionPeriodQueryDto()));
        assertThrows(AccessDeniedException.class, () -> controller.failures(new IngestionFailureQueryDto()));
        assertThrows(AccessDeniedException.class, () -> controller.history(new IngestionHistoryQueryDto()));
        assertThrows(AccessDeniedException.class, () -> controller.event(UUID.randomUUID()));
        verifyNoInteractions(ingestionMonitorQuery);
    }
}
