package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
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
     * CA3: a PROFESOR cannot modify and nothing changes.
     */
    @Test
    @DisplayName("update throws AccessDenied and never calls the service when the role is PROFESOR")
    public void update_rolProfesor_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("PROFESOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class,
                () -> controller.update("PAR-13", "idem-1", "usr-1", validRequest()));
        verifyNoInteractions(parameterService);
    }

    /**
     * An ALUMNO cannot modify either.
     */
    @Test
    @DisplayName("update throws AccessDenied and never calls the service when the role is ALUMNO")
    public void update_rolAlumno_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("ALUMNO");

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
     * A PROFESOR can read the catalog.
     */
    @Test
    @DisplayName("findAll delegates to the service when the role is PROFESOR")
    public void findAll_rolProfesor_delegaEnElServicio() {
        // GIVEN
        authenticateAs("PROFESOR");
        when(parameterService.findAll()).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = controller.findAll();

        // THEN
        assertNotNull(result);
        verify(parameterService).findAll();
    }

    /**
     * A PROFESOR can read one parameter.
     */
    @Test
    @DisplayName("findByKey delegates to the service when the role is PROFESOR")
    public void findByKey_rolProfesor_delegaEnElServicio() {
        // GIVEN
        authenticateAs("PROFESOR");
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
     * An ALUMNO cannot read the catalog.
     */
    @Test
    @DisplayName("findAll throws AccessDenied and never calls the service when the role is ALUMNO")
    public void findAll_rolAlumno_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("ALUMNO");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findAll());
        verifyNoInteractions(parameterService);
    }

    /**
     * An ALUMNO cannot read one parameter.
     */
    @Test
    @DisplayName("findByKey throws AccessDenied and never calls the service when the role is ALUMNO")
    public void findByKey_rolAlumno_lanzaAccessDeniedSinLlamarAlServicio() {
        // GIVEN
        authenticateAs("ALUMNO");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findByKey("PAR-13"));
        verifyNoInteractions(parameterService);
    }

    /**
     * A microservice with SCOPE_READ_PARAMS can read the catalog.
     */
    @Test
    @DisplayName("findAll delegates to the service when principal has authority SCOPE_READ_PARAMS")
    public void findAll_scopeReadParams_delegaEnElServicio() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "svc-challenge-1", null, List.of(new SimpleGrantedAuthority("ROLE_MS"), new SimpleGrantedAuthority("SCOPE_READ_PARAMS"))));
        when(parameterService.findAll()).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = controller.findAll();

        // THEN
        assertNotNull(result);
        verify(parameterService).findAll();
    }

    /**
     * A microservice with SCOPE_READ_PARAMS can read one parameter.
     */
    @Test
    @DisplayName("findByKey delegates to the service when principal has authority SCOPE_READ_PARAMS")
    public void findByKey_scopeReadParams_delegaEnElServicio() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "svc-challenge-1", null, List.of(new SimpleGrantedAuthority("ROLE_MS"), new SimpleGrantedAuthority("SCOPE_READ_PARAMS"))));
        ParameterResponseDto expected = ParameterResponseDto.builder().key("PAR-13").value(3).version(2).build();
        when(parameterService.findByKey("PAR-13")).thenReturn(expected);

        // WHEN
        ParameterResponseDto result = controller.findByKey("PAR-13");

        // THEN
        assertEquals(expected, result);
        verify(parameterService).findByKey("PAR-13");
    }

    /**
     * A microservice without SCOPE_READ_PARAMS cannot read the catalog.
     */
    @Test
    @DisplayName("findAll throws AccessDenied when microservice lacks SCOPE_READ_PARAMS")
    public void findAll_microservicioSinScope_lanzaAccessDenied() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "svc-other-1", null, List.of(new SimpleGrantedAuthority("ROLE_MS"))));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findAll());
        verifyNoInteractions(parameterService);
    }

    /**
     * A microservice with SCOPE_READ_PARAMS cannot modify parameters.
     */
    @Test
    @DisplayName("update throws AccessDenied when caller is a microservice even with SCOPE_READ_PARAMS")
    public void update_microservicioConScope_lanzaAccessDenied() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "svc-challenge-1", null, List.of(new SimpleGrantedAuthority("ROLE_MS"), new SimpleGrantedAuthority("SCOPE_READ_PARAMS"))));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class,
                () -> controller.update("PAR-13", "idem-1", "svc-challenge-1", validRequest()));
        verifyNoInteractions(parameterService);
    }

    /**
     * An ADMIN can read parameter history.
     */
    @Test
    @DisplayName("findHistoryByKey delegates to the service when the role is ADMIN")
    public void findHistoryByKey_rolAdmin_delegaEnElServicio() {
        // GIVEN
        authenticateAs("ADMIN");
        when(parameterService.findHistoryByKey("PAR-13")).thenReturn(List.of());

        // WHEN
        List<ParameterHistoryResponseDto> result = controller.findHistoryByKey("PAR-13");

        // THEN
        assertNotNull(result);
        verify(parameterService).findHistoryByKey("PAR-13");
    }

    /**
     * A PROFESOR cannot read parameter history.
     */
    @Test
    @DisplayName("findHistoryByKey throws AccessDenied when the role is PROFESOR")
    public void findHistoryByKey_rolProfesor_lanzaAccessDenied() {
        // GIVEN
        authenticateAs("PROFESOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findHistoryByKey("PAR-13"));
        verifyNoInteractions(parameterService);
    }

    /**
     * A microservice cannot read parameter history.
     */
    @Test
    @DisplayName("findHistoryByKey throws AccessDenied when caller is a microservice")
    public void findHistoryByKey_microservicio_lanzaAccessDenied() {
        // GIVEN
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "svc-challenge-1", null, List.of(new SimpleGrantedAuthority("ROLE_MS"), new SimpleGrantedAuthority("SCOPE_READ_PARAMS"))));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.findHistoryByKey("PAR-13"));
        verifyNoInteractions(parameterService);
    }
}
