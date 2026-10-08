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
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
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
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.noContent;
import static com.github.tomakehurst.wiremock.client.WireMock.notMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.function.Executable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests of the real {@link T07LlmAdminClient} against a WireMock Gateway
 * (contract Â§2.3): the five operations answer what T07 answers and upstream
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

    /** Activate endpoint of the model used in the stubs. */
    private static final String ACTIVATE_URL = ADMIN + "/evaluator-models/" + MODEL_ID + "/activate";

    /** Deploy endpoint of the credential used in the stubs. */
    private static final String DEPLOY_URL = ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/deployments";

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
        when(tokenProvider.tokenFor("llm-service", "llm.golden-set.manage")).thenReturn("tok-1");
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
        assertThat(models.get(0).getTemperature()).isEqualByComparingTo("0.2");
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
    @DisplayName("A 204 of T07 for the active model also means there is none")
    void findActiveModel_noContent_returnsEmpty() {
        // GIVEN T07 answers 204 without a body
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models/active"))
                .willReturn(aResponse().withStatus(204)));

        // WHEN
        Optional<LlmModelDto> active = client.findActiveModel();

        // THEN
        assertTrue(active.isEmpty());
    }

    @Test
    @DisplayName("A list without a body answers an empty catalog, never null")
    void listEvaluatorModels_noBody_returnsEmptyList() {
        // GIVEN T07 answers 200 without a body
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models"))
                .willReturn(ok()));

        // WHEN
        List<LlmModelDto> models = client.listEvaluatorModels();

        // THEN
        assertTrue(models.isEmpty());
    }

    @Test
    @DisplayName("An unreadable T07 answer maps to a 502, not to unavailable")
    void listEvaluatorModels_unreadableBody_throws502() {
        // GIVEN T07 answers 200 with a body that is not JSON
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models"))
                .willReturn(ok("not-json")));

        // WHEN
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.listEvaluatorModels());

        // THEN the unreadable answer is a 502, not a 503
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("A connection failure of T07 maps to a 503 via ResourceAccessException")
    void findActiveModel_connectionReset_throws503() {
        // GIVEN the connection to T07 is reset
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models/active"))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        // WHEN
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.findActiveModel());

        // THEN the unreachable T07 answers 503
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    @DisplayName("An active model with an unknown status maps to a 502, not an NPE")
    void activateModel_unknownStatus_throws502() {
        // GIVEN T07 activates a model whose status is not in our enum
        String unknownStatus = MODEL_JSON.replace("\"ACTIVE\"", "\"ARCHIVED\"");
        gateway.stubFor(post(urlEqualTo(ADMIN + "/evaluator-models/" + MODEL_ID + "/activate"))
                .willReturn(okJson(unknownStatus)));

        // WHEN
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN the unreadable model is a 502
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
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

        // WHEN the deletion is requested
        Executable call = () -> client.deleteModel(MODEL_ID);

        // THEN it succeeds
        assertDoesNotThrow(call);
    }

    @Test
    @DisplayName("Deploying a model posts the T07 deploy payload to the credential deployments endpoint")
    void deployModel_t07Accepts_returnsTheDeployedModel() {
        // GIVEN T07 accepts the deployment with the T07 wire payload
        gateway.stubFor(post(urlEqualTo(ADMIN + "/provider-credentials/" + CREDENTIAL_ID + "/deployments"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("gpt-4o-mini")))
                .withRequestBody(matchingJsonPath("$.version", equalTo("2024-07-18")))
                .withRequestBody(matchingJsonPath("$.function", equalTo("EVALUATOR")))
                .withRequestBody(matchingJsonPath("$.temperature", equalTo("0.2")))
                .withRequestBody(matchingJsonPath("$.maxTokens", equalTo("800")))
                .withRequestBody(notMatching(".*credentialId.*"))
                .willReturn(okJson(MODEL_JSON)));
        DeployModelRequestDto request = DeployModelRequestDto.builder()
                .credentialId(CREDENTIAL_ID)
                .modelName("gpt-4o-mini")
                .modelVersion("2024-07-18")
                .function(LlmFunction.EVALUATOR)
                .temperature(new BigDecimal("0.2"))
                .maxTokens(800)
                .build();

        // WHEN the deployment is requested
        LlmModelDto deployed = client.deployModel(request);

        // THEN the deployed model is returned
        assertEquals(MODEL_ID, deployed.getId());
        assertEquals("openai", deployed.getProvider());
    }

    @Test
    @DisplayName("A model with an unknown status is skipped, not fatal")
    void listEvaluatorModels_unknownStatus_skipsTheModel() {
        // GIVEN one of the two models carries a status T07 has not in our enum
        String unknownStatus = MODEL_JSON.replace("\"ACTIVE\"", "\"ARCHIVED\"");
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models"))
                .willReturn(okJson("[" + MODEL_JSON + "," + unknownStatus + "]")));

        // WHEN the catalog is listed
        List<LlmModelDto> models = client.listEvaluatorModels();

        // THEN only the readable model is listed
        assertEquals(1, models.size());
        assertEquals(MODEL_ID, models.get(0).getId());
    }

    @Test
    @DisplayName("A 409 of T07 maps to a CONFLICT LlmModelException (RFC 7807)")
    void activateModel_t07Conflict_throwsConflict() {
        // GIVEN T07 rejects the activation with a 409 problem+json
        gateway.stubFor(post(urlEqualTo(ADMIN + "/evaluator-models/" + MODEL_ID + "/activate"))
                .willReturn(aResponse()
                        .withStatus(409)
                        .withHeader("Content-Type", "application/problem+json")
                        .withBody("""
                                {
                                  "type": "about:blank",
                                  "title": "Conflict",
                                  "detail": "A model is already ACTIVE for this function"
                                }
                                """)));

        // WHEN the activation is attempted
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN the conflict reaches the ADMIN
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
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

    @Test
    @DisplayName("An active model without a function maps to a 502, not an NPE")
    void activateModel_nullFunction_throws502() {
        // GIVEN T07 answers a model whose function is null
        String nullFunction = MODEL_JSON.replace("\"EVALUATOR\"", "null");
        gateway.stubFor(post(urlEqualTo(ADMIN + "/evaluator-models/" + MODEL_ID + "/activate"))
                .willReturn(okJson(nullFunction)));

        // WHEN
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN the unreadable model is a 502
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    @DisplayName("A model with a null status is skipped in the catalog, not fatal")
    void listEvaluatorModels_nullStatus_skipsTheModel() {
        // GIVEN one of the two models has a null status
        String nullStatus = MODEL_JSON.replace("\"ACTIVE\"", "null");
        gateway.stubFor(get(urlEqualTo(ADMIN + "/evaluator-models"))
                .willReturn(okJson("[" + MODEL_JSON + "," + nullStatus + "]")));

        // WHEN
        List<LlmModelDto> models = client.listEvaluatorModels();

        // THEN only the readable model is listed
        assertEquals(1, models.size());
        assertEquals(MODEL_ID, models.get(0).getId());
    }

    @Test
    @DisplayName("Activating a model sends the Backoffice service token as Bearer")
    void activateModel_t07Accepts_sendsTheServiceToken() {
        // GIVEN T07 accepts the activation
        gateway.stubFor(post(urlEqualTo(ACTIVATE_URL))
                .willReturn(okJson(MODEL_JSON)));

        // WHEN the model is activated
        client.activateModel(MODEL_ID);

        // THEN the single call carried the token of the Backoffice
        gateway.verify(1, postRequestedFor(urlEqualTo(ACTIVATE_URL))
                .withHeader("Authorization", equalTo("Bearer tok-1")));
    }

    @Test
    @DisplayName("Activating a model while T07 answers 503 maps to SERVICE_UNAVAILABLE and is not retried")
    void activateModel_t07Down_throws503WithoutRetry() {
        // GIVEN T07 answers 503
        gateway.stubFor(post(urlEqualTo(ACTIVATE_URL))
                .willReturn(aResponse().withStatus(503)));

        // WHEN the activation is attempted
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN the ADMIN gets a 503 and the activation reached T07 exactly once
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
        gateway.verify(1, postRequestedFor(urlEqualTo(ACTIVATE_URL)));
    }

    @Test
    @DisplayName("Activating a model when the connection to T07 is reset maps to 503 and is not retried")
    void activateModel_connectionReset_throws503WithoutRetry() {
        // GIVEN the connection to T07 is reset during the activation
        gateway.stubFor(post(urlEqualTo(ACTIVATE_URL))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        // WHEN the activation is attempted
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN the unreachable T07 answers 503 and no second activation was sent
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
        gateway.verify(1, postRequestedFor(urlEqualTo(ACTIVATE_URL)));
    }

    @Test
    @DisplayName("Activating an unknown model maps the T07 404 to NOT_FOUND, not to an empty result")
    void activateModel_unknownModel_throwsNotFound() {
        // GIVEN T07 does not know the model
        gateway.stubFor(post(urlEqualTo(ACTIVATE_URL))
                .willReturn(problem(404, "not_found", "Model not found")));

        // WHEN the activation is attempted
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN the ADMIN gets a 404 with the reason of T07
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertTrue(exception.getReason().contains("Model not found"));
    }

    @Test
    @DisplayName("Activating a disabled model maps the T07 409 deployment_disabled to CONFLICT with its detail")
    void activateModel_deploymentDisabled_throwsConflictWithDetail() {
        // GIVEN T07 rejects the activation because the deployment is disabled
        gateway.stubFor(post(urlEqualTo(ACTIVATE_URL))
                .willReturn(problem(409, "deployment_disabled", "The deployment is disabled")));

        // WHEN the activation is attempted
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN the conflict reaches the ADMIN with the reason of T07
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertTrue(exception.getReason().contains("The deployment is disabled"));
    }

    @Test
    @DisplayName("Activating a model when T07 refuses the service token maps to BAD_GATEWAY")
    void activateModel_t07RejectsCredentials_throws502() {
        // GIVEN T07 refuses the service token of the Backoffice
        gateway.stubFor(post(urlEqualTo(ACTIVATE_URL))
                .willReturn(aResponse().withStatus(401)));

        // WHEN the activation is attempted
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.activateModel(MODEL_ID));

        // THEN it is our credential problem, not a login problem of the ADMIN
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
        // the 401 renews the token and the same activation is sent once more
        gateway.verify(2, postRequestedFor(urlEqualTo(ACTIVATE_URL)));
    }

    @Test
    @DisplayName("Deploying a model with a disabled credential maps the T07 409 to CONFLICT with its detail")
    void deployModel_credentialNotActive_throwsConflictWithDetail() {
        // GIVEN T07 rejects the deployment because the credential is disabled
        gateway.stubFor(post(urlEqualTo(DEPLOY_URL))
                .willReturn(problem(409, "provider_credential_not_active", "The credential is disabled")));

        // WHEN the deployment is requested
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.deployModel(deployRequest()));

        // THEN the conflict reaches the ADMIN with the reason of T07
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertTrue(exception.getReason().contains("The credential is disabled"));
    }

    @Test
    @DisplayName("Deploying a model with an unknown credential maps the T07 404 to NOT_FOUND")
    void deployModel_unknownCredential_throwsNotFound() {
        // GIVEN T07 does not know the credential
        gateway.stubFor(post(urlEqualTo(DEPLOY_URL))
                .willReturn(problem(404, "not_found", "Credential not found")));

        // WHEN the deployment is requested
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> client.deployModel(deployRequest()));

        // THEN the ADMIN gets a 404 with the reason of T07
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertTrue(exception.getReason().contains("Credential not found"));
    }

    private static ResponseDefinitionBuilder problem(int status, String errorCode, String detail) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"title\":\"T07 problem\",\"status\":" + status
                        + ",\"error\":\"" + errorCode + "\",\"detail\":\"" + detail + "\"}");
    }

    private static DeployModelRequestDto deployRequest() {
        return DeployModelRequestDto.builder()
                .credentialId(CREDENTIAL_ID)
                .modelName("gpt-4o-mini")
                .modelVersion("2024-07-18")
                .function(LlmFunction.EVALUATOR)
                .temperature(new BigDecimal("0.2"))
                .maxTokens(800)
                .build();
    }
}
