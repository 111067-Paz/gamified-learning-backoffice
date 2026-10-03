package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientProperties;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelStatus;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.model.LlmModelException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07ErrorTranslator;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07RestClientFactory;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.noContent;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests of the real {@link T07LlmAdminClient} against a WireMock Gateway
 * (contract §2.3): the five operations answer what T07 answers and upstream
 * errors map to {@link LlmModelException}.
 */
@Tag("unit")
class T07LlmAdminClientTest {

    /** Admin prefix of T07 behind the Gateway. */
    private static final String ADMIN = "/api/llm/admin";

    /** Model id used in the stubs. */
    private static final UUID MODEL_ID = UUID.fromString("9b1e2c3a-0000-4000-8000-000000000010");

    /** Credential id used in the deploy stub. */
    private static final UUID CREDENTIAL_ID = UUID.fromString("9b1e2c3a-0000-4000-8000-000000000020");

    /** Evaluator model as T07 answers. */
    private static final String MODEL_JSON = """
            {
              "deploymentId": "9b1e2c3a-0000-4000-8000-000000000010",
              "provider": "openai",
              "model": "gpt-4o-mini",
              "version": "2024-07-18",
              "function": "EVALUATOR",
              "status": "ACTIVE",
              "temperature": 0.2,
              "maxTokens": 800
            }
            """;

    private WireMockServer gateway;
    private T07LlmAdminClient client;

    @BeforeEach
    void setUp() {
        gateway = new WireMockServer(options().dynamicPort());
        gateway.start();
        ServiceTokenProvider tokenProvider = mock(ServiceTokenProvider.class);
        when(tokenProvider.tokenFor("llm-service", "llm.calibration.manage")).thenReturn("tok-1");
        T07ClientProperties properties = new T07ClientProperties();
        properties.setRetryBackoffMs(0);
        RestClient restClient = T07RestClientFactory.create(RestClient.builder(), gateway.baseUrl(),
                properties, tokenProvider);
        client = new T07LlmAdminClient(restClient, new T07ErrorTranslator(new ObjectMapper()));
    }

    @AfterEach
    void tearDown() {
        gateway.stop();
    }

    @Test
    @DisplayName("Listing the evaluator models maps the T07 answer to the facade DTO")
    void listEvaluatorModels_t07Answers_listIsMapped() {
        // GIVEN T07 answers one evaluator model
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models"))
                .willReturn(okJson("[" + MODEL_JSON + "]")));

        // WHEN
        List<LlmModelDto> models = client.listEvaluatorModels();

        // THEN
        assertEquals(1, models.size());
        assertEquals(MODEL_ID, models.get(0).getId());
        assertEquals("openai", models.get(0).getProvider());
        assertEquals("gpt-4o-mini", models.get(0).getModelName());
        assertEquals("2024-07-18", models.get(0).getModelVersion());
        assertEquals(LlmFunction.EVALUATOR, models.get(0).getFunction());
        assertEquals(LlmModelStatus.ACTIVE, models.get(0).getStatus());
        assertEquals(new BigDecimal("0.2"), models.get(0).getTemperature());
        assertEquals(800, models.get(0).getMaxTokens());
    }

    @Test
    @DisplayName("The active model is returned when T07 answers one")
    void findActiveModel_activeExists_returnsIt() {
        // GIVEN T07 answers the active model
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models/active"))
                .willReturn(okJson(MODEL_JSON)));

        // WHEN
        Optional<LlmModelDto> active = client.findActiveModel();

        // THEN
        assertTrue(active.isPresent());
        assertEquals(MODEL_ID, active.get().getId());
    }

    @Test
    @DisplayName("A 404 of T07 means there is no active model, not an error")
    void findActiveModel_noneActive_returnsEmpty() {
        // GIVEN T07 answers 404 for the active model
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models/active"))
                .willReturn(aResponse().withStatus(404)));

        // WHEN
        Optional<LlmModelDto> active = client.findActiveModel();

        // THEN
        assertTrue(active.isEmpty());
    }

    @Test
    @DisplayName("Activating a model posts to its activate endpoint and maps the answer")
    void activateModel_t07Accepts_returnsTheActivatedModel() {
        // GIVEN T07 accepts the activation
        gateway.stubFor(post(urlEqualTo(ADMIN + "/evaluator-models/" + MODEL_ID + "/activate"))
                .willReturn(okJson(MODEL_JSON)));

        // WHEN
        LlmModelDto activated = client.activateModel(MODEL_ID);

        // THEN
        assertEquals(MODEL_ID, activated.getId());
        assertEquals(LlmModelStatus.ACTIVE, activated.getStatus());
    }

    @Test
    @DisplayName("Deleting a model calls its delete endpoint and succeeds on 204")
    void deleteModel_t07Answers204_doesNotThrow() {
        // GIVEN T07 answers 204
        gateway.stubFor(delete(urlEqualTo(ADMIN + "/evaluator-models/" + MODEL_ID))
                .willReturn(noContent()));

        // WHEN / THEN
        client.deleteModel(MODEL_ID);
    }

    @Test
    @DisplayName("Deploying a model posts to the credential deployments endpoint and maps the answer")
    void deployModel_t07Accepts_returnsTheDeployedModel() {
        // GIVEN T07 accepts the deployment
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/deployments"))
                .willReturn(okJson(MODEL_JSON)));
        DeployModelRequestDto request = DeployModelRequestDto.builder()
                .credentialId(CREDENTIAL_ID)
                .modelName("gpt-4o-mini")
                .modelVersion("2024-07-18")
                .function(LlmFunction.EVALUATOR)
                .temperature(new BigDecimal("0.2"))
                .maxTokens(800)
                .build();

        // WHEN
        LlmModelDto deployed = client.deployModel(request);

        // THEN
        assertEquals(MODEL_ID, deployed.getId());
        assertEquals("openai", deployed.getProvider());
    }

    @Test
    @DisplayName("An unavailable T07 maps to a 503 LlmModelException")
    void listEvaluatorModels_t07Down_throws503() {
        // GIVEN T07 answers 503
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models"))
                .willReturn(aResponse().withStatus(503)));

        // WHEN
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.listEvaluatorModels());

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    @DisplayName("A 401 of T07 is the Backoffice credential problem and maps to 502")
    void listEvaluatorModels_t07RejectsCredentials_throws502() {
        // GIVEN T07 refuses the service token
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models"))
                .willReturn(aResponse().withStatus(401)));

        // WHEN
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.listEvaluatorModels());

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }
}