package ar.edu.utn.frc.tup.p4.administration.controllers.llm.calibration;

import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationService;
import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Role rules of {@link LlmCalibrationProfileController} (@PreAuthorize ADMIN)
 * exercised over HTTP, with the real {@link GlobalExceptionHandler}: a denial is
 * checked as a 403 ErrorApi and the service is never reached. The Gateway filter
 * chain (401 without identity) is covered by GatewaySecurityIntegrationTest.
 */
@SpringJUnitWebConfig(LlmCalibrationProfileControllerSecurityTest.TestConfig.class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Tag("security")
@DisplayName("LlmCalibrationProfileController security")
class LlmCalibrationProfileControllerSecurityTest {

    private static final String PROFILE_URL = "/api/backoffice/llm/golden-set/profile";

    private static final String ACCESS_DENIED_MESSAGE = "Access denied: insufficient permissions";

    /**
     * Minimal web context: MVC, method security, the controller, a mocked use
     * case and the real exception handler.
     */
    @Configuration
    @EnableWebMvc
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        LlmCalibrationService calibrationService() {
            return Mockito.mock(LlmCalibrationService.class);
        }

        @Bean
        LlmCalibrationProfileController llmCalibrationProfileController(LlmCalibrationService calibrationService) {
            return new LlmCalibrationProfileController(calibrationService);
        }

        @Bean
        GlobalExceptionHandler globalExceptionHandler() {
            return new GlobalExceptionHandler();
        }
    }

    private final MockMvc mockMvc;

    private final LlmCalibrationService calibrationService;

    LlmCalibrationProfileControllerSecurityTest(WebApplicationContext webApplicationContext,
            LlmCalibrationService calibrationService) {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        this.calibrationService = calibrationService;
    }

    @BeforeEach
    void resetMock() {
        Mockito.reset(calibrationService);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ADMIN reads the profile")
    void getProfile_adminRole_isAllowed() throws Exception {
        // GIVEN
        authenticateAs(List.of("ROLE_ADMIN"));
        when(calibrationService.getInstitutionalProfile()).thenReturn(Optional.of(Map.of("k", "v")));

        // WHEN / THEN
        mockMvc.perform(get(PROFILE_URL)).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0} gets 403 ErrorApi and the service is never called")
    @ValueSource(strings = {"ROLE_PROFESSOR", "ROLE_STUDENT", "ROLE_GESTOR", "ROLE_MS"})
    @DisplayName("Any role but ADMIN is denied")
    void getProfile_notAdmin_returns403WithErrorApi(String role) throws Exception {
        // GIVEN
        authenticateAs(List.of(role));

        // WHEN / THEN
        mockMvc.perform(get(PROFILE_URL))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(HttpStatus.FORBIDDEN.value()))
                .andExpect(jsonPath("$.error").value(HttpStatus.FORBIDDEN.getReasonPhrase()))
                .andExpect(jsonPath("$.message").value(ACCESS_DENIED_MESSAGE));
        verifyNoInteractions(calibrationService);
    }

    private void authenticateAs(List<String> authorities) {
        List<GrantedAuthority> grantedAuthorities = authorities.stream()
                .map(SimpleGrantedAuthority::new)
                .map(GrantedAuthority.class::cast)
                .toList();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("usr-1", null, grantedAuthorities));
    }
}
