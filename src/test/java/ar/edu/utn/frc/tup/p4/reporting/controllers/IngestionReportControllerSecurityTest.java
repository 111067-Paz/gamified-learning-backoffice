package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.services.IngestedEventQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionStatsQuery;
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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests that the ingestion monitor endpoints are ADMIN only (@PreAuthorize),
 * over a minimal context with method security, as ParameterControllerSecurityTest does.
 */
@SpringJUnitConfig(IngestionReportControllerSecurityTest.TestConfig.class)
class IngestionReportControllerSecurityTest {

    /**
     * Minimal context: method security, the controller and mocked ports.
     */
    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        IngestionStatsQuery ingestionStatsQuery() {
            return Mockito.mock(IngestionStatsQuery.class);
        }

        @Bean
        IngestedEventQuery ingestedEventQuery() {
            return Mockito.mock(IngestedEventQuery.class);
        }

        @Bean
        IngestionReportController ingestionReportController(IngestionStatsQuery ingestionStatsQuery,
                                                            IngestedEventQuery ingestedEventQuery) {
            return new IngestionReportController(ingestionStatsQuery, ingestedEventQuery);
        }
    }

    @Autowired
    private IngestionReportController controller;

    @Autowired
    private IngestionStatsQuery ingestionStatsQuery;

    @Autowired
    private IngestedEventQuery ingestedEventQuery;

    @BeforeEach
    void resetMocks() {
        Mockito.reset(ingestionStatsQuery, ingestedEventQuery);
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
    @DisplayName("ADMIN consulta la frescura por tema")
    void findFreshness_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        when(ingestionStatsQuery.findAllSourceStats()).thenReturn(List.of());

        // WHEN
        controller.findFreshness();

        // THEN
        verify(ingestionStatsQuery).findAllSourceStats();
    }

    @Test
    @DisplayName("PROFESOR no puede consultar la frescura")
    void findFreshness_profesor_isDenied() {
        // GIVEN
        authenticateAs("PROFESOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findFreshness());
        verifyNoInteractions(ingestionStatsQuery);
    }

    @Test
    @DisplayName("ADMIN consulta los últimos eventos")
    void findLatestEvents_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        when(ingestedEventQuery.findLatestEvents(null, 50)).thenReturn(List.of());

        // WHEN
        controller.findLatestEvents(null, 50);

        // THEN
        verify(ingestedEventQuery).findLatestEvents(null, 50);
    }

    @Test
    @DisplayName("ALUMNO no puede consultar los últimos eventos")
    void findLatestEvents_alumno_isDenied() {
        // GIVEN
        authenticateAs("ALUMNO");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findLatestEvents(null, 50));
        verifyNoInteractions(ingestedEventQuery);
    }
}
