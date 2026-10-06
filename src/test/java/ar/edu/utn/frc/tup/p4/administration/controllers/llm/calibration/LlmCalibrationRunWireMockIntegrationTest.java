package ar.edu.utn.frc.tup.p4.administration.controllers.llm.calibration;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests of the institutional calibration runs facade (HU06, 06-T5,
 * Taiga #4542): a request with the Gateway headers goes through security, the
 * controller, the service and the real T07 client, against a WireMock that
 * plays the Gateway, the token endpoint and llm-service. The bodies follow the
 * T07 code (CalibrationRunResponse, Page and RunDetail of tpi-llm).
 */
@Tag("integration")
@SpringBootTest(properties = {
        "app.integration.t07.enabled=true",
        "app.integration.t07.read-timeout-ms=500",
        "app.integration.t07.retry-backoff-ms=0",
        "app.integration.service-client.client-id=backoffice-service",
        "app.integration.service-client.client-secret=it-secret"
})
class LlmCalibrationRunWireMockIntegrationTest {

    private static final String FACADE_RUNS_PATH = "/api/backoffice/llm/golden-set/runs";
    private static final String T07_RUNS_URL = "/api/llm/admin/institutional-calibration/runs";
    private static final String RUN_ID = "9b1e2c3a-0000-4000-8000-000000000030";
    private static final String T07_RUN_URL = T07_RUNS_URL + "/" + RUN_ID;
    private static final String TOKEN_URL = "/api/users/public/auth/token";
    private static final String SERVICE_TOKEN = "it-service-token";
    private static final String INSTITUTIONAL_SCOPE = "llm.institutional-calibration.manage";
    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    private static final String UUID_PATTERN = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";

    /** One institutional run as T07 answers it (CalibrationRunResponse, snake_case). */
    private static final String T07_RUN = """
            {"id":"9b1e2c3a-0000-4000-8000-000000000030","course_id":null,"stage":"PLATFORM",
             "state":"EXPIRED","progress":100,"rubric_version_id":"r-1","golden_set_version_id":"g-1",
             "model_deployment_id":"d-1","mae_final":4.5,"max_individual_error":9,"reason":null,
             "created_at":"2026-10-06T12:00:00Z","finished_at":"2026-10-06T12:05:00Z",
             "failure_code":null,"failure_detail":null,"expiration_reason":"MONTHLY_RECALIBRATION"}
            """;

    private static final WireMockServer GATEWAY = startGateway();

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    private static WireMockServer startGateway() {
        WireMockServer server = new WireMockServer(options().dynamicPort());
        server.start();
        return server;
    }

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        registry.add("app.integration.gateway.base-url", GATEWAY::baseUrl);
    }

    @AfterAll
    static void stopGateway() {
        GATEWAY.stop();
    }

    @BeforeEach
    void setUp() {
        GATEWAY.resetAll();
        GATEWAY.stubFor(post(urlEqualTo(TOKEN_URL))
                .willReturn(okJson("{\"access_token\":\"" + SERVICE_TOKEN + "\",\"expires_in\":600}")));
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
    }

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request
                .header("X-Principal-Type", "user")
                .header("X-User-Id", "usr-admin-1")
                .header("X-User-Roles", "ADMIN");
    }

    private static MockHttpServletRequestBuilder listAsAdmin() {
        return asAdmin(MockMvcRequestBuilders.get(FACADE_RUNS_PATH));
    }

    private static MockHttpServletRequestBuilder startAsAdmin() {
        return asAdmin(MockMvcRequestBuilders.post(FACADE_RUNS_PATH));
    }

    @Test
    @DisplayName("The ADMIN gets the runs of the T07 items page, unwrapped and with every snake_case field")
    void listRuns_t07AnswersItemsPage_returnsTheRunsUnchanged() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_RUNS_URL)).willReturn(okJson("{\"items\":[" + T07_RUN + "]}")));

        // WHEN / THEN
        mockMvc.perform(listAsAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(RUN_ID))
                .andExpect(jsonPath("$[0].stage").value("PLATFORM"))
                .andExpect(jsonPath("$[0].state").value("EXPIRED"))
                .andExpect(jsonPath("$[0].model_deployment_id").value("d-1"))
                .andExpect(jsonPath("$[0].mae_final").value(4.5))
                .andExpect(jsonPath("$[0].max_individual_error").value(9))
                .andExpect(jsonPath("$[0].expiration_reason").value("MONTHLY_RECALIBRATION"));
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("The call to T07 carries the service token issued for llm-service with the institutional scope")
    void listRuns_anyCall_requestsAndSendsTheServiceToken() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_RUNS_URL)).willReturn(okJson("{\"items\":[]}")));

        // WHEN
        mockMvc.perform(listAsAdmin()).andExpect(status().isOk());

        // THEN
        GATEWAY.verify(postRequestedFor(urlEqualTo(TOKEN_URL))
                .withRequestBody(matchingJsonPath("$.audience", equalTo("llm-service")))
                .withRequestBody(matchingJsonPath("$.grantType", equalTo("client_credentials")))
                .withRequestBody(matchingJsonPath("$.clientId", equalTo("backoffice-service")))
                .withRequestBody(matchingJsonPath("$.scope", equalTo(INSTITUTIONAL_SCOPE))));
        GATEWAY.verify(getRequestedFor(urlEqualTo(T07_RUNS_URL))
                .withHeader("Authorization", equalTo("Bearer " + SERVICE_TOKEN)));
    }

    @Test
    @DisplayName("Starting a run forwards the Idempotency-Key and the X-Request-Id of the ADMIN and answers 202")
    void startRun_withIdempotencyKey_forwardsItAndReturns202() throws Exception {
        // GIVEN
        String key = "7c1f0c5e-3a55-4d0f-9d2b-6f1f8f0f2a10";
        GATEWAY.stubFor(post(urlEqualTo(T07_RUNS_URL)).willReturn(aResponse().withStatus(202)
                .withHeader("Content-Type", "application/json").withBody(T07_RUN)));

        // WHEN
        mockMvc.perform(startAsAdmin().header(IDEMPOTENCY_HEADER, key).header("X-Request-Id", "req-it-4542"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(RUN_ID))
                .andExpect(jsonPath("$.state").value("EXPIRED"));

        // THEN
        GATEWAY.verify(1, postRequestedFor(urlEqualTo(T07_RUNS_URL))
                .withHeader(IDEMPOTENCY_HEADER, equalTo(key))
                .withHeader("X-Request-Id", equalTo("req-it-4542")));
    }

    @Test
    @DisplayName("Starting a run without an Idempotency-Key, as the screen does, sends T07 a generated UUID")
    void startRun_withoutIdempotencyKey_sendsAGeneratedUuid() throws Exception {
        // GIVEN
        GATEWAY.stubFor(post(urlEqualTo(T07_RUNS_URL)).willReturn(aResponse().withStatus(202)));

        // WHEN
        mockMvc.perform(startAsAdmin()).andExpect(status().isAccepted());

        // THEN
        GATEWAY.verify(1, postRequestedFor(urlEqualTo(T07_RUNS_URL))
                .withHeader(IDEMPOTENCY_HEADER, matching(UUID_PATTERN)));
    }

    @Test
    @DisplayName("An unavailable T07 answers 503 to a start without retrying it")
    void startRun_t07Unavailable_returns503WithoutRetry() throws Exception {
        // GIVEN
        GATEWAY.stubFor(post(urlEqualTo(T07_RUNS_URL)).willReturn(aResponse().withStatus(503)));

        // WHEN
        mockMvc.perform(startAsAdmin())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));

        // THEN
        GATEWAY.verify(1, postRequestedFor(urlEqualTo(T07_RUNS_URL)));
    }

    @Test
    @DisplayName("A start without institutional profile, a 409 of T07, reaches the ADMIN as 409 in the ErrorApi shape")
    void startRun_t07AnswersConflict_returns409ErrorApi() throws Exception {
        // GIVEN T07 answers its IllegalStateException handler: 409 without an error code
        GATEWAY.stubFor(post(urlEqualTo(T07_RUNS_URL)).willReturn(aResponse().withStatus(409)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"status\":409,"
                        + "\"detail\":\"Configure el perfil institucional antes de calibrar\"}")));

        // WHEN
        mockMvc.perform(startAsAdmin())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").exists());

        // THEN
        GATEWAY.verify(1, postRequestedFor(urlEqualTo(T07_RUNS_URL)));
    }

    @Test
    @DisplayName("A 403 of T07 on a start is a Backoffice credential problem: 502 in the ErrorApi shape")
    void startRun_t07Answers403_returns502ErrorApi() throws Exception {
        // GIVEN
        GATEWAY.stubFor(post(urlEqualTo(T07_RUNS_URL)).willReturn(aResponse().withStatus(403)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"status\":403,\"error\":\"forbidden\"}")));

        // WHEN / THEN
        mockMvc.perform(startAsAdmin())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    @DisplayName("The ADMIN gets the run detail of T07 unchanged: the run and its errors by dimension")
    void getRun_t07AnswersDetail_returnsRunAndDimensionErrorsUnchanged() throws Exception {
        // GIVEN T07 answers its RunDetail: the run nested under run, the errors keyed by dimension
        GATEWAY.stubFor(get(urlEqualTo(T07_RUN_URL)).willReturn(okJson(
                "{\"run\":" + T07_RUN + ",\"dimension_errors\":{\"CORRECTNESS\":4.3,\"CLARITY\":2.0}}")));

        // WHEN / THEN
        mockMvc.perform(asAdmin(MockMvcRequestBuilders.get(FACADE_RUNS_PATH + "/" + RUN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.run.id").value(RUN_ID))
                .andExpect(jsonPath("$.run.state").value("EXPIRED"))
                .andExpect(jsonPath("$.dimension_errors.CORRECTNESS").value(4.3))
                .andExpect(jsonPath("$.dimension_errors.CLARITY").value(2.0));
    }

    @Test
    @DisplayName("A run id that is not a UUID is rejected with 400 before any call to T07")
    void getRun_idNotAUuid_returns400WithoutCallingT07() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = asAdmin(MockMvcRequestBuilders.get(FACADE_RUNS_PATH + "/not-a-uuid"));

        // WHEN
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // THEN
        GATEWAY.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    @DisplayName("A PROFESSOR cannot start a run: 403 before any call to T07")
    void startRun_professor_returns403WithoutCallingT07() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder professor = MockMvcRequestBuilders.post(FACADE_RUNS_PATH)
                .header("X-Principal-Type", "user")
                .header("X-User-Id", "usr-prof-1")
                .header("X-User-Roles", "PROFESSOR");

        // WHEN
        mockMvc.perform(professor).andExpect(status().isForbidden());

        // THEN
        GATEWAY.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    @DisplayName("A request without Gateway identity is rejected with 401 before any call to T07")
    void listRuns_withoutIdentity_returns401WithoutCallingT07() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder anonymous = MockMvcRequestBuilders.get(FACADE_RUNS_PATH);

        // WHEN
        mockMvc.perform(anonymous).andExpect(status().isUnauthorized());

        // THEN
        GATEWAY.verify(0, anyRequestedFor(anyUrl()));
    }
}
