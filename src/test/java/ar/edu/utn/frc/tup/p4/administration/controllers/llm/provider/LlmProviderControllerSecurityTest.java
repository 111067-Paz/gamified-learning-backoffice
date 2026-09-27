package ar.edu.utn.frc.tup.p4.administration.controllers.llm.provider;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Method security tests for {@link LlmProviderController} evaluating role authorization rules.
 */
@SpringJUnitConfig(LlmProviderControllerSecurityTest.TestConfig.class)
public class LlmProviderControllerSecurityTest {

    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        public LlmProviderService providerService() {
            return Mockito.mock(LlmProviderService.class);
        }

        @Bean
        public LlmProviderController providerController(LlmProviderService providerService) {
            return new LlmProviderController(providerService);
        }
    }

    @Autowired
    private LlmProviderController controller;

    @Autowired
    private LlmProviderService providerService;

    @AfterEach
    public void tearDown() {
        SecurityContextHolder.clearContext();
        Mockito.reset(providerService);
    }

    @Test
    @DisplayName("Admin role can invoke listProviders")
    public void listProviders_whenRoleIsAdmin_shouldSucceed() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "admin-user", "N/A", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        );
        when(providerService.getProviders()).thenReturn(List.of());

        // WHEN & THEN
        assertDoesNotThrow(() -> controller.listProviders());
        verify(providerService).getProviders();
    }

    @Test
    @DisplayName("Professor role is denied access to listProviders")
    public void listProviders_whenRoleIsProfessor_shouldThrowAccessDenied() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "prof-user", "N/A", List.of(new SimpleGrantedAuthority("ROLE_PROFESSOR"))
                )
        );

        // WHEN & THEN
        assertThrows(AccessDeniedException.class, () -> controller.listProviders());
        verifyNoInteractions(providerService);
    }

    @Test
    @DisplayName("Student role is denied access to listProviders")
    public void listProviders_whenRoleIsStudent_shouldThrowAccessDenied() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "student-user", "N/A", List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))
                )
        );

        // WHEN & THEN
        assertThrows(AccessDeniedException.class, () -> controller.listProviders());
        verifyNoInteractions(providerService);
    }

    @Test
    @DisplayName("Anonymous invocation throws AuthenticationCredentialsNotFoundException")
    public void listProviders_whenUnauthenticated_shouldThrowException() {
        // GIVEN: empty context

        // WHEN & THEN
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> controller.listProviders());
        verifyNoInteractions(providerService);
    }
}
