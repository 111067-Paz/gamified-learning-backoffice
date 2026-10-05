package ar.edu.utn.frc.tup.p4.administration.controllers.llm.provider;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.CreateProviderCredentialRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.DiscoveredModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelResponseDto;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebMvc unit tests for {@link LlmProviderController}.
 */
@ExtendWith(MockitoExtension.class)
public class LlmProviderControllerTest {

    private static final String BASE_URL = "/api/backoffice/llm";

    @Mock
    private LlmProviderService providerService;

    @InjectMocks
    private LlmProviderController controller;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("GET /providers returns 200 and list of providers")
    public void listProviders_shouldReturn200AndList() throws Exception {
        // GIVEN
        List<ProviderSummaryDto> providers = List.of(
                ProviderSummaryDto.builder().providerKey("anthropic").displayName("Anthropic").status("ACTIVE").build()
        );
        when(providerService.getProviders()).thenReturn(providers);

        // WHEN & THEN
        mockMvc.perform(get(BASE_URL + "/providers")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].provider_key").value("anthropic"))
                .andExpect(jsonPath("$[0].display_name").value("Anthropic"))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));

        verify(providerService).getProviders();
    }

    @Test
    @DisplayName("GET /provider-credentials returns 200 and list of credentials")
    public void listCredentials_shouldReturn200AndList() throws Exception {
        // GIVEN
        UUID credentialId = UUID.randomUUID();
        List<ProviderCredentialSummaryDto> credentials = List.of(
                ProviderCredentialSummaryDto.builder()
                        .credentialId(credentialId)
                        .providerKey("anthropic")
                        .displayName("Production Claude")
                        .status("ACTIVE")
                        .createdAt(Instant.now())
                        .build()
        );
        when(providerService.getCredentials()).thenReturn(credentials);

        // WHEN & THEN
        mockMvc.perform(get(BASE_URL + "/provider-credentials")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].credential_id").value(credentialId.toString()))
                .andExpect(jsonPath("$[0].provider_key").value("anthropic"));

        verify(providerService).getCredentials();
    }

    @Test
    @DisplayName("POST /provider-credentials returns 201 and Location header")
    public void createCredential_whenValid_shouldReturn201() throws Exception {
        // GIVEN
        UUID credentialId = UUID.randomUUID();
        ProviderCredentialSummaryDto created = ProviderCredentialSummaryDto.builder()
                .credentialId(credentialId)
                .providerKey("anthropic")
                .displayName("Production Claude")
                .status("ACTIVE")
                .createdAt(Instant.now())
                .build();

        when(providerService.createCredential(any(CreateProviderCredentialRequestDto.class))).thenReturn(created);

        String requestJson = "{\"provider_key\":\"anthropic\",\"display_name\":\"Production Claude\"}";

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL + "/provider-credentials")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/backoffice/llm/provider-credentials/" + credentialId))
                .andExpect(jsonPath("$.credential_id").value(credentialId.toString()))
                .andExpect(jsonPath("$.provider_key").value("anthropic"));

        verify(providerService).createCredential(any(CreateProviderCredentialRequestDto.class));
    }

    @Test
    @DisplayName("POST /provider-credentials parses camelCase input via aliases")
    public void createCredential_whenCamelCaseInput_shouldReturn201() throws Exception {
        // GIVEN
        UUID credentialId = UUID.randomUUID();
        ProviderCredentialSummaryDto created = ProviderCredentialSummaryDto.builder()
                .credentialId(credentialId)
                .providerKey("anthropic")
                .displayName("Production Claude")
                .status("ACTIVE")
                .createdAt(Instant.now())
                .build();

        when(providerService.createCredential(any(CreateProviderCredentialRequestDto.class))).thenReturn(created);

        String requestJson = "{\"providerKey\":\"anthropic\",\"displayName\":\"Production Claude\"}";

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL + "/provider-credentials")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/backoffice/llm/provider-credentials/" + credentialId))
                .andExpect(jsonPath("$.credential_id").value(credentialId.toString()))
                .andExpect(jsonPath("$.provider_key").value("anthropic"));

        verify(providerService).createCredential(any(CreateProviderCredentialRequestDto.class));
    }

    @Test
    @DisplayName("POST /provider-credentials returns 400 when missing required fields")
    public void createCredential_whenMissingFields_shouldReturn400() throws Exception {
        // GIVEN
        String invalidJson = "{\"provider_key\":\"\"}";

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL + "/provider-credentials")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("DELETE /provider-credentials/{id} returns 204")
    public void disableCredential_shouldReturn204() throws Exception {
        // GIVEN
        UUID credentialId = UUID.randomUUID();
        doNothing().when(providerService).disableCredential(credentialId);

        // WHEN & THEN
        mockMvc.perform(delete(BASE_URL + "/provider-credentials/" + credentialId))
                .andExpect(status().isNoContent());

        verify(providerService).disableCredential(credentialId);
    }

    @Test
    @DisplayName("POST /provider-credentials/{id}/discover-models returns 200")
    public void discoverModels_shouldReturn200AndList() throws Exception {
        // GIVEN
        UUID credentialId = UUID.randomUUID();
        List<DiscoveredModelDto> models = List.of(
                DiscoveredModelDto.builder().modelId("claude-3-7-sonnet").name("Claude 3.7").build()
        );
        when(providerService.discoverModels(credentialId)).thenReturn(models);

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL + "/provider-credentials/" + credentialId + "/discover-models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].model_id").value("claude-3-7-sonnet"));

        verify(providerService).discoverModels(credentialId);
    }

    @Test
    @DisplayName("POST /provider-credentials/{id}/test-model returns 200")
    public void testModel_shouldReturn200AndOutcome() throws Exception {
        // GIVEN
        UUID credentialId = UUID.randomUUID();
        TestModelResponseDto outcome = TestModelResponseDto.builder()
                .modelId("claude-3-7-sonnet")
                .success(true)
                .message("OK")
                .latencyMs(150L)
                .build();
        when(providerService.testModel(eq(credentialId), any(TestModelRequestDto.class))).thenReturn(outcome);

        String requestJson = "{\"model_id\":\"claude-3-7-sonnet\"}";

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL + "/provider-credentials/" + credentialId + "/test-model")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model_id").value("claude-3-7-sonnet"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.latency_ms").value(150));

        verify(providerService).testModel(eq(credentialId), any(TestModelRequestDto.class));
    }

    @Test
    @DisplayName("POST /provider-credentials/{id}/test-model parses camelCase input via aliases")
    public void testModel_whenCamelCaseInput_shouldReturn200AndOutcome() throws Exception {
        // GIVEN
        UUID credentialId = UUID.randomUUID();
        TestModelResponseDto outcome = TestModelResponseDto.builder()
                .modelId("claude-3-7-sonnet")
                .success(true)
                .message("OK")
                .latencyMs(150L)
                .build();
        when(providerService.testModel(eq(credentialId), any(TestModelRequestDto.class))).thenReturn(outcome);

        String requestJson = "{\"modelId\":\"claude-3-7-sonnet\"}";

        // WHEN & THEN
        mockMvc.perform(post(BASE_URL + "/provider-credentials/" + credentialId + "/test-model")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model_id").value("claude-3-7-sonnet"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.latency_ms").value(150));

        verify(providerService).testModel(eq(credentialId), any(TestModelRequestDto.class));
    }
}
