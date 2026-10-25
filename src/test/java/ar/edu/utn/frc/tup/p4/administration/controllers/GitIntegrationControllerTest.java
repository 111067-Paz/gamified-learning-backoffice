package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.GitIntegrationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.ResolvedGitIntegrationDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP mapping of the global Git integration: literals of the contract, snake_case
 * and validation. Authorization is evaluated in {@code SecurityExpressionsTest}.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for GitIntegrationController")
class GitIntegrationControllerTest {

    /** Base path of the administrative endpoints. */
    private static final String BASE_URL = "/api/backoffice/git-integrations/global-repository";

    /** Idempotency header. */
    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    /** Actor header injected by the Gateway. */
    private static final String USER_ID_HEADER = "X-User-Id";

    /** Mocked use case port. */
    @Mock
    private GitIntegrationService service;

    /** Controller under test. */
    @InjectMocks
    private GitIntegrationController controller;

    /** MockMvc over the controller alone. */
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addPlaceholderValue("app.api.private-path", "/api/backoffice")
                .build();
    }

    private GitIntegrationResponseDto response(boolean enabled) {
        return GitIntegrationResponseDto.builder().provider("GITHUB").organization("challenge-templates-dev")
                .apiBaseUrl("https://api.github.com").installationId(12345678L).enabled(enabled).status("ACTIVE")
                .updatedAt(Instant.parse("2026-10-17T15:05:00Z")).build();
    }

    @Test
    @DisplayName("POST /installations accepts an absent body and returns the URL in snake_case")
    void startInstallation_absentBody_returns201() throws Exception {
        // GIVEN
        when(service.startInstallation("admin-1"))
                .thenReturn(StartInstallationResponseDto.builder()
                        .authorizationUrl("https://github.com/apps/x/installations/new?state=s")
                        .expiresAt(Instant.parse("2026-10-17T15:30:00Z")).build());

        // WHEN / THEN
        mockMvc.perform(post(BASE_URL + "/installations").header(USER_ID_HEADER, "admin-1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorization_url").value("https://github.com/apps/x/installations/new?state=s"))
                .andExpect(jsonPath("$.expires_at").value("2026-10-17T15:30:00Z"));
        verify(service).startInstallation("admin-1");
    }

    @Test
    @DisplayName("POST /installations accepts an empty JSON object and returns the URL")
    void startInstallation_emptyJsonBody_returns201() throws Exception {
        // GIVEN
        when(service.startInstallation("admin-1"))
                .thenReturn(StartInstallationResponseDto.builder()
                        .authorizationUrl("https://github.com/apps/x/installations/new?state=s")
                        .expiresAt(Instant.parse("2026-10-17T15:30:00Z")).build());

        // WHEN / THEN
        mockMvc.perform(post(BASE_URL + "/installations").header(USER_ID_HEADER, "admin-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorization_url").value("https://github.com/apps/x/installations/new?state=s"))
                .andExpect(jsonPath("$.expires_at").value("2026-10-17T15:30:00Z"));
        verify(service).startInstallation("admin-1");
    }

    @Test
    @DisplayName("POST /installations ignores a legacy organization in the body")
    void startInstallation_legacyBody_ignoresOrganization() throws Exception {
        // GIVEN
        when(service.startInstallation("admin-1"))
                .thenReturn(StartInstallationResponseDto.builder()
                        .authorizationUrl("https://github.com/apps/x/installations/new?state=s")
                        .expiresAt(Instant.parse("2026-10-17T15:30:00Z")).build());

        // WHEN / THEN
        mockMvc.perform(post(BASE_URL + "/installations").header(USER_ID_HEADER, "admin-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organization\":\"challenge-templates-dev\"}"))
                .andExpect(status().isCreated());
        verify(service).startInstallation("admin-1");
    }

    @Test
    @DisplayName("POST /installations answers 409 when an installation is pending")
    void startInstallation_pending_returns409() throws Exception {
        // GIVEN
        when(service.startInstallation("admin-1")).thenThrow(new BusinessConflictException("pending"));

        // WHEN / THEN
        mockMvc.perform(post(BASE_URL + "/installations").header(USER_ID_HEADER, "admin-1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("pending"));
    }

    @Test
    @DisplayName("GET answers 200 with the administrative view in snake_case")
    void find_configured_returns200() throws Exception {
        // GIVEN
        when(service.find()).thenReturn(response(true));

        // WHEN / THEN
        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("GITHUB"))
                .andExpect(jsonPath("$.api_base_url").value("https://api.github.com"))
                .andExpect(jsonPath("$.installation_id").value(12345678))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.updated_at").value("2026-10-17T15:05:00Z"));
    }

    @Test
    @DisplayName("GET answers 404 when the integration was never configured")
    void find_notConfigured_returns404() throws Exception {
        // GIVEN
        when(service.find()).thenThrow(new ResourceNotFoundException("not configured"));

        // WHEN / THEN
        mockMvc.perform(get(BASE_URL)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PUT delegates the switch, the key and the actor")
    void update_validBody_delegates() throws Exception {
        // GIVEN
        when(service.updateEnabled(false, "key-1", "admin-1")).thenReturn(response(false));

        // WHEN / THEN
        mockMvc.perform(put(BASE_URL).header(IDEMPOTENCY_HEADER, "key-1").header(USER_ID_HEADER, "admin-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        verify(service).updateEnabled(false, "key-1", "admin-1");
    }

    @Test
    @DisplayName("PUT answers 400 without Idempotency-Key, without enabled or with extra fields")
    void update_invalidRequest_returns400() throws Exception {
        // GIVEN
        // Four invalid requests and no stubbed service

        // WHEN / THEN
        mockMvc.perform(put(BASE_URL).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(BASE_URL).header(IDEMPOTENCY_HEADER, "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(BASE_URL).header(IDEMPOTENCY_HEADER, "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"organization\":\"other\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(BASE_URL).header(IDEMPOTENCY_HEADER, "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"installation_id\":1}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("PUT answers 409 when the key was used with another body")
    void update_keyReused_returns409() throws Exception {
        // GIVEN
        when(service.updateEnabled(true, "key-1", null)).thenThrow(new BusinessConflictException("reused"));

        // WHEN / THEN
        mockMvc.perform(put(BASE_URL).header(IDEMPOTENCY_HEADER, "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("GET /resolved returns exactly the four technical fields")
    void resolve_ready_returnsOnlyTechnicalFields() throws Exception {
        // GIVEN
        when(service.resolve()).thenReturn(ResolvedGitIntegrationDto.builder().provider("GITHUB")
                .organization("challenge-templates-dev").apiBaseUrl("https://api.github.com")
                .installationId(12345678L).build());

        // WHEN / THEN
        mockMvc.perform(get(BASE_URL + "/resolved"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("GITHUB"))
                .andExpect(jsonPath("$.organization").value("challenge-templates-dev"))
                .andExpect(jsonPath("$.api_base_url").value("https://api.github.com"))
                .andExpect(jsonPath("$.installation_id").value(12345678))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.enabled").doesNotExist())
                .andExpect(jsonPath("$.status").doesNotExist());
    }

    @Test
    @DisplayName("GET /resolved answers 404 when the integration was never configured")
    void resolve_notConfigured_returns404() throws Exception {
        // GIVEN
        when(service.resolve()).thenThrow(new ResourceNotFoundException("none"));

        // WHEN / THEN
        mockMvc.perform(get(BASE_URL + "/resolved")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /resolved answers 409 when the integration is not operable")
    void resolve_notOperable_returns409() throws Exception {
        // GIVEN
        when(service.resolve()).thenThrow(new BusinessConflictException("not ready"));

        // WHEN / THEN
        mockMvc.perform(get(BASE_URL + "/resolved")).andExpect(status().isConflict());
    }
}
