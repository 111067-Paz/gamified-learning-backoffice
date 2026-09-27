package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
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

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests the role rules of ParameterController (@PreAuthorize) over a minimal context with method security
 * enabled only for the test. The real wiring (gateway headers filter and SecurityConfig) is verified by the
 * integration tests.
 */
@SpringJUnitConfig(ParameterControllerSecurityTest.TestConfig.class)
public class ParameterControllerSecurityTest {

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
        public GlobalParameterService parameterService() {
            return Mockito.mock(GlobalParameterService.class);
        }

        /**
         * Controller under test.
         * @param parameterService the mocked port
         * @return the controller
         */
        @Bean
        public ParameterController parameterController(GlobalParameterService parameterService) {
            return new ParameterController(parameterService);
        }
    }

    /**
     * Controller proxied with method security.
     */
    @Autowired
    private ParameterController controller;

    /**
     * Mocked use case port.
     */
    @Autowired
    private GlobalParameterService parameterService;

    /**
     * Resets the mock before each test.
     */
    @BeforeEach
    public void resetMock() {
        Mockito.reset(parameterService);
    }

    /**
     * Clears the security context after each test.
     */
    @AfterEach
    public void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /**
     * Helper to authenticate the current thread with a single role.
     */
    private void authenticateAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "usr-1", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /**
     * Helper to build a valid request.
     */
    private UpdateParameterRequestDto validRequest() {
        return new UpdateParameterRequestDto(4, "Ajuste acordado en la reunion de catedra");
    }

    /**
     * CA3: a PROFESSOR cannot modify and nothing changes.
     */
    @Test
    @DisplayName("update throws AccessDenied and never calls the service when the role is PROFESSOR")
    public void update_rolProfesor_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("PROFESSOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class,
                () -> controller.update("PAR-13", "idem-1", "usr-1", validRequest()));
        verifyNoInteractions(parameterService);
    }

    /**
     * A STUDENT cannot modify either.
     */
    @Test
    @DisplayName("update throws AccessDenied and never calls the service when the role is STUDENT")
    public void update_rolAlumno_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("STUDENT");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class,
                () -> controller.update("PAR-13", "idem-1", "usr-1", validRequest()));
        verifyNoInteractions(parameterService);
    }

    /**
     * An ADMIN can modify.
     */
    @Test
    @DisplayName("update delegates to the service when the role is ADMIN")
    public void update_rolAdmin_delegaEnElServicio() {
        // GIVEN
        authenticateAs("ADMIN");
        UpdateParameterRequestDto request = validRequest();
        ParameterResponseDto expected = ParameterResponseDto.builder().key("PAR-13").value(4).version(3).build();
        when(parameterService.update(anyString(), any(UpdateParameterRequestDto.class), anyString(), anyString()))
                .thenReturn(expected);

        // WHEN
        ParameterResponseDto result = controller.update("PAR-13", "idem-1", "usr-1", request);

        // THEN
        assertEquals(expected, result);
        verify(parameterService).update("PAR-13", request, "idem-1", "usr-1");
    }

    /**
     * A PROFESSOR can read the catalog.
     */
    @Test
    @DisplayName("findAll delegates to the service when the role is PROFESSOR")
    public void findAll_rolProfesor_delegaEnElServicio() {
        // GIVEN
        authenticateAs("PROFESSOR");
        when(parameterService.findAll()).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = controller.findAll();

        // THEN
        assertNotNull(result);
        verify(parameterService).findAll();
    }

    /**
     * A PROFESSOR can read one parameter.
     */
    @Test
    @DisplayName("findByKey delegates to the service when the role is PROFESSOR")
    public void findByKey_rolProfesor_delegaEnElServicio() {
        // GIVEN
        authenticateAs("PROFESSOR");
        ParameterResponseDto expected = ParameterResponseDto.builder().key("PAR-13").value(3).version(2).build();
        when(parameterService.findByKey("PAR-13")).thenReturn(expected);

        // WHEN
        ParameterResponseDto result = controller.findByKey("PAR-13");

        // THEN
        assertEquals(expected, result);
    }

    /**
     * An ADMIN can read the catalog.
     */
    @Test
    @DisplayName("findAll delegates to the service when the role is ADMIN")
    public void findAll_rolAdmin_delegaEnElServicio() {
        // GIVEN
        authenticateAs("ADMIN");
        when(parameterService.findAll()).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = controller.findAll();

        // THEN
        assertNotNull(result);
        verify(parameterService).findAll();
    }

    /**
     * A STUDENT cannot read the catalog.
     */
    @Test
    @DisplayName("findAll throws AccessDenied and never calls the service when the role is STUDENT")
    public void findAll_rolAlumno_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("STUDENT");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findAll());
        verifyNoInteractions(parameterService);
    }

    /**
     * A STUDENT cannot read one parameter.
     */
    @Test
    @DisplayName("findByKey throws AccessDenied and never calls the service when the role is STUDENT")
    public void findByKey_rolAlumno_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("STUDENT");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findByKey("PAR-13"));
        verifyNoInteractions(parameterService);
    }

    /**
     * Another microservice with the MS role and the read scope can read the catalog.
     */
    @Test
    @DisplayName("findAll delegates to the service for a service caller with MS and the read scope")
    public void findAll_serviceWithMsAndReadScope_delegatesToService() {
        // GIVEN
        authenticateWith("ROLE_MS", "SCOPE_READ_PARAMS");
        when(parameterService.findAll()).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = controller.findAll();

        // THEN
        assertNotNull(result);
        verify(parameterService).findAll();
    }

    /**
     * The read scope alone is not enough: the Gateway contract also requires the MS role.
     */
    @Test
    @DisplayName("findByKey throws AccessDenied for a service caller with the read scope but without MS")
    public void findByKey_serviceWithReadScopeWithoutMs_throwsAccessDenied() {
        // GIVEN
        authenticateWith("SCOPE_READ_PARAMS");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findByKey("PAR-13"));
        verifyNoInteractions(parameterService);
    }

    /**
     * Helper to authenticate the current thread with raw authorities.
     */
    private void authenticateWith(String... authorities) {
        List<SimpleGrantedAuthority> granted = new ArrayList<>();
        for (String authority : authorities) {
            granted.add(new SimpleGrantedAuthority(authority));
        }
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("svc-1", null, granted));
    }
}
