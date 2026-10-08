package ar.edu.utn.frc.tup.p4.administration.services.llm.provider.impl;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientProperties;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.CreateProviderCredentialRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.DiscoveredModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelResponseDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.provider.LlmProviderException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07ErrorTranslator;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07RestClientFactory;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.noContent;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests of the real {@link T07LlmProviderClient} against WireMock
 * (04-T2): provider listing, credentials management, model discovery and
 * connectivity testing, verifying both ApiPage wrapper and bare array
 * shapes, plus snake_case and camelCase wire deserialization.
 */
@Tag("unit")
class T07LlmProviderClientTest {

    private static final String ADMIN = "/api/llm/admin";
    private static final UUID CREDENTIAL_ID = UUID.fromString("9b1e2c3a-0000-4000-8000-000000000020");

    private static final String PROVIDER_SNAKE_JSON = """
            {
              "provider_key": "openai",
              "display_name": "OpenAI",
              "status": "ACTIVE"
            }
            """;

    private static final String PROVIDER_CAMEL_JSON = """
            {
              "providerKey": "openai",
              "displayName": "OpenAI",
              "status": "ACTIVE"
            }
            """;

    private static final String CREDENTIAL_SNAKE_JSON = """
            {
              "credential_id": "9b1e2c3a-0000-4000-8000-000000000020",
              "provider_key": "openai",
              "display_name": "Prod OpenAI Key",
              "status": "ACTIVE",
              "created_at": "2026-09-01T12:00:00Z"
            }
            """;

    private static final String CREDENTIAL_CAMEL_JSON = """
            {
              "credentialId": "9b1e2c3a-0000-4000-8000-000000000020",
              "providerKey": "openai",
              "displayName": "Prod OpenAI Key",
              "status": "ACTIVE",
              "createdAt": "2026-09-01T12:00:00Z"
            }
            """;

    private static final String DISCOVERED_MODEL_SNAKE_JSON = """
            {
              "model_id": "gpt-4o",
              "name": "GPT-4o",
              "description": "High-intelligence flagship model",
              "context_window": 128000
            }
            """;

    private static final String DISCOVERED_MODEL_CAMEL_JSON = """
            {
              "modelId": "gpt-4o",
              "name": "GPT-4o",
              "description": "High-intelligence flagship model",
              "contextWindow": 128000
            }
            """;

    private static final String TEST_MODEL_RESPONSE_SNAKE_JSON = """
            {
              "model_id": "gpt-4o",
              "success": true,
              "message": "Connection verified successfully",
              "latency_ms": 142
            }
            """;

    private static final String TEST_MODEL_RESPONSE_CAMEL_JSON = """
            {
              "modelId": "gpt-4o",
              "success": true,
              "message": "Connection verified successfully",
              "latencyMs": 142
            }
            """;

    private WireMockServer gateway;
    private T07LlmProviderClient client;
    private RestClient restClient;
    private T07ErrorTranslator translator;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        gateway = new WireMockServer(options().dynamicPort());
        gateway.start();
        ServiceTokenProvider tokenProvider = mock(ServiceTokenProvider.class);
        when(tokenProvider.tokenFor("llm-service", "llm.golden-set.manage")).thenReturn("tok-1");
        T07ClientProperties properties = new T07ClientProperties();
        properties.setRetryBackoffMs(0);
        restClient = T07RestClientFactory.create(RestClient.builder(), gateway.baseUrl(),
                properties, tokenProvider);

        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        translator = new T07ErrorTranslator(objectMapper);
        client = new T07LlmProviderClient(restClient, translator, objectMapper);
    }

    @AfterEach
    void tearDown() {
        gateway.stop();
    }

    @Test
    @DisplayName("Listing installed providers with ApiPage wrapper maps to DTO list")
    void listInstalledProviders_t07AnswersApiPage_listIsMapped() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(okJson("{\"items\": [" + PROVIDER_SNAKE_JSON + "]}")));

        List<ProviderSummaryDto> providers = client.listInstalledProviders();

        assertEquals(1, providers.size());
        assertEquals("openai", providers.get(0).getProviderKey());
        assertEquals("OpenAI", providers.get(0).getDisplayName());
        assertEquals("ACTIVE", providers.get(0).getStatus());
    }

    @Test
    @DisplayName("Listing installed providers with bare array fallback maps to DTO list")
    void listInstalledProviders_bareArray_listIsMapped() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(okJson("[" + PROVIDER_SNAKE_JSON + "]")));

        List<ProviderSummaryDto> providers = client.listInstalledProviders();

        assertEquals(1, providers.size());
        assertEquals("openai", providers.get(0).getProviderKey());
        assertEquals("OpenAI", providers.get(0).getDisplayName());
        assertEquals("ACTIVE", providers.get(0).getStatus());
    }

    @Test
    @DisplayName("Listing installed providers with camelCase fields maps to DTO list")
    void listInstalledProviders_camelCase_listIsMapped() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(okJson("{\"items\": [" + PROVIDER_CAMEL_JSON + "]}")));

        List<ProviderSummaryDto> providers = client.listInstalledProviders();

        assertEquals(1, providers.size());
        assertEquals("openai", providers.get(0).getProviderKey());
        assertEquals("OpenAI", providers.get(0).getDisplayName());
        assertEquals("ACTIVE", providers.get(0).getStatus());
    }

    @Test
    @DisplayName("Listing installed providers with empty body answers an empty list")
    void listInstalledProviders_noBody_returnsEmptyList() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(ok()));

        List<ProviderSummaryDto> providers = client.listInstalledProviders();

        assertNotNull(providers);
        assertTrue(providers.isEmpty());
    }

    @Test
    @DisplayName("Listing installed providers with unreadable body throws 502 BAD_GATEWAY")
    void listInstalledProviders_unreadableBody_throws502() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(ok("invalid-json")));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.listInstalledProviders());

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Listing installed providers with object missing items throws 502 BAD_GATEWAY")
    void listInstalledProviders_missingItemsField_throws502() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(okJson("{\"invalid\": true}")));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.listInstalledProviders());

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Listing provider credentials with ApiPage wrapper maps to DTOs")
    void listProviderCredentials_t07AnswersApiPage_listIsMapped() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(okJson("{\"items\": [" + CREDENTIAL_SNAKE_JSON + "]}")));

        List<ProviderCredentialSummaryDto> credentials = client.listProviderCredentials();

        assertEquals(1, credentials.size());
        assertEquals(CREDENTIAL_ID, credentials.get(0).getCredentialId());
        assertEquals("openai", credentials.get(0).getProviderKey());
        assertEquals("Prod OpenAI Key", credentials.get(0).getDisplayName());
        assertEquals("ACTIVE", credentials.get(0).getStatus());
        assertEquals(Instant.parse("2026-09-01T12:00:00Z"), credentials.get(0).getCreatedAt());
    }

    @Test
    @DisplayName("Listing provider credentials with bare array fallback maps to DTOs")
    void listProviderCredentials_bareArray_listIsMapped() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(okJson("[" + CREDENTIAL_SNAKE_JSON + "]")));

        List<ProviderCredentialSummaryDto> credentials = client.listProviderCredentials();

        assertEquals(1, credentials.size());
        assertEquals(CREDENTIAL_ID, credentials.get(0).getCredentialId());
        assertEquals("openai", credentials.get(0).getProviderKey());
        assertEquals("Prod OpenAI Key", credentials.get(0).getDisplayName());
        assertEquals("ACTIVE", credentials.get(0).getStatus());
        assertEquals(Instant.parse("2026-09-01T12:00:00Z"), credentials.get(0).getCreatedAt());
    }

    @Test
    @DisplayName("Listing provider credentials with camelCase fields maps to DTOs")
    void listProviderCredentials_camelCase_listIsMapped() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(okJson("{\"items\": [" + CREDENTIAL_CAMEL_JSON + "]}")));

        List<ProviderCredentialSummaryDto> credentials = client.listProviderCredentials();

        assertEquals(1, credentials.size());
        assertEquals(CREDENTIAL_ID, credentials.get(0).getCredentialId());
        assertEquals("openai", credentials.get(0).getProviderKey());
        assertEquals("Prod OpenAI Key", credentials.get(0).getDisplayName());
        assertEquals("ACTIVE", credentials.get(0).getStatus());
        assertEquals(Instant.parse("2026-09-01T12:00:00Z"), credentials.get(0).getCreatedAt());
    }

    @Test
    @DisplayName("Listing provider credentials with empty body returns an empty list")
    void listProviderCredentials_noBody_returnsEmptyList() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(ok()));

        List<ProviderCredentialSummaryDto> credentials = client.listProviderCredentials();

        assertNotNull(credentials);
        assertTrue(credentials.isEmpty());
    }

    @Test
    @DisplayName("Listing provider credentials with unreadable body throws 502 BAD_GATEWAY")
    void listProviderCredentials_unreadableBody_throws502() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(ok("not-json")));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.listProviderCredentials());

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Creating provider credential posts snake_case and returns summary DTO without secrets")
    void createProviderCredential_t07Accepts_returnsCreatedCredential() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials"))
                .withRequestBody(matchingJsonPath("$.provider_key", equalTo("openai")))
                .withRequestBody(matchingJsonPath("$.display_name", equalTo("Prod OpenAI Key")))
                .withRequestBody(matchingJsonPath("$.secrets.apiKey", equalTo("sk-secret-12345")))
                .willReturn(okJson(CREDENTIAL_SNAKE_JSON)));

        CreateProviderCredentialRequestDto request = CreateProviderCredentialRequestDto.builder()
                .providerKey("openai")
                .displayName("Prod OpenAI Key")
                .secrets(Map.of("apiKey", "sk-secret-12345"))
                .build();

        ProviderCredentialSummaryDto created = client.createProviderCredential(request);

        assertEquals(CREDENTIAL_ID, created.getCredentialId());
        assertEquals("openai", created.getProviderKey());
        assertEquals("Prod OpenAI Key", created.getDisplayName());
        assertEquals("ACTIVE", created.getStatus());
        assertEquals(Instant.parse("2026-09-01T12:00:00Z"), created.getCreatedAt());
    }

    @Test
    @DisplayName("Creating provider credential parses camelCase response via aliases")
    void createProviderCredential_camelCaseResponse_returnsCreatedCredential() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(okJson(CREDENTIAL_CAMEL_JSON)));

        CreateProviderCredentialRequestDto request = CreateProviderCredentialRequestDto.builder()
                .providerKey("openai")
                .displayName("Prod OpenAI Key")
                .build();

        ProviderCredentialSummaryDto created = client.createProviderCredential(request);

        assertEquals(CREDENTIAL_ID, created.getCredentialId());
        assertEquals("openai", created.getProviderKey());
        assertEquals("Prod OpenAI Key", created.getDisplayName());
        assertEquals("ACTIVE", created.getStatus());
    }

    @Test
    @DisplayName("Creating provider credential with unreadable answer throws 502 BAD_GATEWAY")
    void createProviderCredential_unreadableBody_throws502() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(ok("invalid-response")));

        CreateProviderCredentialRequestDto request = CreateProviderCredentialRequestDto.builder()
                .providerKey("openai")
                .displayName("Prod OpenAI Key")
                .build();

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.createProviderCredential(request));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Disabling provider credential sends DELETE and completes successfully on 204")
    void disableProviderCredential_t07Answers204_doesNotThrow() {
        gateway.stubFor(delete(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID))
                .willReturn(noContent()));

        Executable call = () -> client.disableProviderCredential(CREDENTIAL_ID);

        assertDoesNotThrow(call);
    }

    @Test
    @DisplayName("Disabling provider credential mapping 404 from upstream RFC 7807 problem")
    void disableProviderCredential_upstreamNotFound_throws404() {
        gateway.stubFor(delete(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID))
                .willReturn(aResponse()
                        .withStatus(404)
                        .withHeader("Content-Type", "application/problem+json")
                        .withBody("""
                                {
                                  "type": "about:blank",
                                  "title": "Not Found",
                                  "detail": "Credential not found"
                                }
                                """)));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.disableProviderCredential(CREDENTIAL_ID));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    @Test
    @DisplayName("Discovering provider models with ApiPage wrapper returns discovered models")
    void discoverProviderModels_t07AnswersApiPage_listIsMapped() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/discover-models"))
                .willReturn(okJson("{\"items\": [" + DISCOVERED_MODEL_SNAKE_JSON + "]}")));

        List<DiscoveredModelDto> models = client.discoverProviderModels(CREDENTIAL_ID);

        assertEquals(1, models.size());
        assertEquals("gpt-4o", models.get(0).getModelId());
        assertEquals("GPT-4o", models.get(0).getName());
        assertEquals("High-intelligence flagship model", models.get(0).getDescription());
        assertEquals(128000, models.get(0).getContextWindow());
    }

    @Test
    @DisplayName("Discovering provider models with bare array fallback returns discovered models")
    void discoverProviderModels_bareArray_listIsMapped() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/discover-models"))
                .willReturn(okJson("[" + DISCOVERED_MODEL_SNAKE_JSON + "]")));

        List<DiscoveredModelDto> models = client.discoverProviderModels(CREDENTIAL_ID);

        assertEquals(1, models.size());
        assertEquals("gpt-4o", models.get(0).getModelId());
        assertEquals("GPT-4o", models.get(0).getName());
        assertEquals("High-intelligence flagship model", models.get(0).getDescription());
        assertEquals(128000, models.get(0).getContextWindow());
    }

    @Test
    @DisplayName("Discovering provider models with camelCase fields returns discovered models")
    void discoverProviderModels_camelCase_listIsMapped() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/discover-models"))
                .willReturn(okJson("{\"items\": [" + DISCOVERED_MODEL_CAMEL_JSON + "]}")));

        List<DiscoveredModelDto> models = client.discoverProviderModels(CREDENTIAL_ID);

        assertEquals(1, models.size());
        assertEquals("gpt-4o", models.get(0).getModelId());
        assertEquals("GPT-4o", models.get(0).getName());
        assertEquals(128000, models.get(0).getContextWindow());
    }

    @Test
    @DisplayName("Discovering provider models with empty body returns empty list")
    void discoverProviderModels_noBody_returnsEmptyList() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/discover-models"))
                .willReturn(ok()));

        List<DiscoveredModelDto> models = client.discoverProviderModels(CREDENTIAL_ID);

        assertNotNull(models);
        assertTrue(models.isEmpty());
    }

    @Test
    @DisplayName("Discovering provider models with unreadable body throws 502 BAD_GATEWAY")
    void discoverProviderModels_unreadableBody_throws502() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/discover-models"))
                .willReturn(ok("invalid-json")));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.discoverProviderModels(CREDENTIAL_ID));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Testing provider model posts snake_case and returns result")
    void testProviderModel_t07Accepts_returnsResult() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/test-model"))
                .withRequestBody(matchingJsonPath("$.model_id", equalTo("gpt-4o")))
                .willReturn(okJson(TEST_MODEL_RESPONSE_SNAKE_JSON)));

        TestModelRequestDto request = TestModelRequestDto.builder()
                .modelId("gpt-4o")
                .build();

        TestModelResponseDto response = client.testProviderModel(CREDENTIAL_ID, request);

        assertEquals("gpt-4o", response.getModelId());
        assertTrue(response.isSuccess());
        assertEquals("Connection verified successfully", response.getMessage());
        assertEquals(142L, response.getLatencyMs());
    }

    @Test
    @DisplayName("Testing provider model parses camelCase response via aliases")
    void testProviderModel_camelCaseResponse_returnsResult() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/test-model"))
                .willReturn(okJson(TEST_MODEL_RESPONSE_CAMEL_JSON)));

        TestModelRequestDto request = TestModelRequestDto.builder()
                .modelId("gpt-4o")
                .build();

        TestModelResponseDto response = client.testProviderModel(CREDENTIAL_ID, request);

        assertEquals("gpt-4o", response.getModelId());
        assertTrue(response.isSuccess());
        assertEquals(142L, response.getLatencyMs());
    }

    @Test
    @DisplayName("Testing provider model with unreadable body throws 502 BAD_GATEWAY")
    void testProviderModel_unreadableBody_throws502() {
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/test-model"))
                .willReturn(ok("malformed-json")));

        TestModelRequestDto request = TestModelRequestDto.builder()
                .modelId("gpt-4o")
                .build();

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.testProviderModel(CREDENTIAL_ID, request));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("A connection reset by T07 maps to a 503 SERVICE_UNAVAILABLE")
    void listInstalledProviders_connectionReset_throws503() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.listInstalledProviders());

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    @DisplayName("An unavailable T07 maps to 503 SERVICE_UNAVAILABLE")
    void listInstalledProviders_t07Down_throws503() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(aResponse().withStatus(503)));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.listInstalledProviders());

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    @DisplayName("A 401 response from T07 maps to 502 BAD_GATEWAY")
    void listInstalledProviders_t07Unauthorized_throws502() {
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(aResponse().withStatus(401)));

        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.listInstalledProviders());

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Listing installed providers with a blank body answers an empty list")
    void listInstalledProviders_blankBody_returnsEmptyList() {
        // GIVEN T07 answers a whitespace-only body
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(ok("   ")));

        // WHEN
        List<ProviderSummaryDto> providers = client.listInstalledProviders();

        // THEN the blank body is treated as no items
        assertNotNull(providers);
        assertTrue(providers.isEmpty());
    }

    @Test
    @DisplayName("Listing installed providers with a non-array items field throws 502 BAD_GATEWAY")
    void listInstalledProviders_itemsNotAnArray_throws502() {
        // GIVEN T07 answers an object whose items field is a scalar
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(okJson("{\"items\": 5}")));

        // WHEN
        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.listInstalledProviders());

        // THEN the unreadable wrapper is a 502
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Creating provider credential with an empty body throws 502 BAD_GATEWAY")
    void createProviderCredential_emptyBody_throws502() {
        // GIVEN T07 answers 200 without a body
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials"))
                .willReturn(ok()));
        CreateProviderCredentialRequestDto request = CreateProviderCredentialRequestDto.builder()
                .providerKey("openai")
                .displayName("Prod OpenAI Key")
                .build();

        // WHEN
        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.createProviderCredential(request));

        // THEN an unreadable answer is a 502
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("Testing provider model with an empty body throws 502 BAD_GATEWAY")
    void testProviderModel_emptyBody_throws502() {
        // GIVEN T07 answers 200 without a body
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/test-model"))
                .willReturn(ok()));
        TestModelRequestDto request = TestModelRequestDto.builder().modelId("gpt-4o").build();

        // WHEN
        LlmProviderException exception = assertThrows(LlmProviderException.class,
                () -> client.testProviderModel(CREDENTIAL_ID, request));

        // THEN an unreadable answer is a 502
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("The three-argument constructor falls back to a default mapper when given null")
    void constructor_nullMapper_usesDefaultMapper() {
        // GIVEN the client is built with a null ObjectMapper
        T07LlmProviderClient nullMapperClient = new T07LlmProviderClient(restClient, translator, null);
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(okJson("{\"items\": [" + PROVIDER_SNAKE_JSON + "]}")));

        // WHEN
        List<ProviderSummaryDto> providers = nullMapperClient.listInstalledProviders();

        // THEN the default mapper parses the response
        assertEquals(1, providers.size());
        assertEquals("openai", providers.get(0).getProviderKey());
    }

    @Test
    @DisplayName("The two-argument constructor builds its own default mapper")
    void constructor_twoArguments_buildsDefaultMapper() {
        // GIVEN the client is built with the two-argument constructor
        T07LlmProviderClient twoArgClient = new T07LlmProviderClient(restClient, translator);
        gateway.stubFor(get(urlEqualTo(ADMIN + "/providers"))
                .willReturn(okJson("{\"items\": [" + PROVIDER_CAMEL_JSON + "]}")));

        // WHEN
        List<ProviderSummaryDto> providers = twoArgClient.listInstalledProviders();

        // THEN the default mapper parses the response through the aliases
        assertEquals(1, providers.size());
        assertEquals("openai", providers.get(0).getProviderKey());
    }
}
