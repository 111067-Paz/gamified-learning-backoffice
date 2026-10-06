package ar.edu.utn.frc.tup.p4.administration.controllers.llm.calibration;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.annotation.DirtiesContext;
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
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests of the institutional calibration profile facade (HU06, 06-T5,
 * Taiga #4542): a request with the Gateway headers goes through security, the
 * controller, the service and the real T07 client, against a WireMock that
 * plays the Gateway, the token endpoint and llm-service.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "app.integration.t07.enabled=true",
        "app.integration.t07.read-timeout-ms=500",
        "app.integration.t07.retry-backoff-ms=0",
        "app.integration.service-client.client-id=backoffice-service",
        "app.integration.service-client.client-secret=it-secret"
})
class LlmCalibrationProfileWireMockIntegrationTest {

    private static final String FACADE_PATH = "/api/backoffice/llm/golden-set/profile";
    private static final String T07_PROFILE_URL = "/api/llm/admin/institutional-calibration/profile";
    private static final String TOKEN_URL = "/api/users/public/auth/token";
    private static final String SERVICE_TOKEN = "it-service-token";
    private static final String INSTITUTIONAL_SCOPE = "llm.institutional-calibration.manage";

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

    private static MockHttpServletRequestBuilder asAdmin() {
        return MockMvcRequestBuilders.get(FACADE_PATH)
                .header("X-Principal-Type", "user")
                .header("X-User-Id", "usr-admin-1")
                .header("X-User-Roles", "ADMIN");
    }

    @Test
    @DisplayName("The ADMIN gets the snake_case profile exactly as T07 sends it")
    void getProfile_t07AnswersProfile_returnsItUnchanged() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(okJson("""
                {"rubric_version_id":"r-1","golden_set_version_id":"g-1","max_individual_error":10}
                """)));

        // WHEN / THEN
        mockMvc.perform(asAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rubric_version_id").value("r-1"))
                .andExpect(jsonPath("$.golden_set_version_id").value("g-1"))
                .andExpect(jsonPath("$.max_individual_error").value(10));
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("The call to T07 carries the service token issued for llm-service with the institutional scope")
    void getProfile_anyCall_requestsAndSendsTheServiceToken() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(okJson("{}")));

        // WHEN
        mockMvc.perform(asAdmin()).andExpect(status().isOk());

        // THEN
        GATEWAY.verify(postRequestedFor(urlEqualTo(TOKEN_URL))
                .withRequestBody(matchingJsonPath("$.audience", equalTo("llm-service")))
                .withRequestBody(matchingJsonPath("$.grantType", equalTo("client_credentials")))
                .withRequestBody(matchingJsonPath("$.clientId", equalTo("backoffice-service")))
                .withRequestBody(matchingJsonPath("$.scope", equalTo(INSTITUTIONAL_SCOPE))));
        GATEWAY.verify(getRequestedFor(urlEqualTo(T07_PROFILE_URL))
                .withHeader("Authorization", equalTo("Bearer " + SERVICE_TOKEN)));
    }

    @Test
    @DisplayName("The incoming X-Request-Id reaches T07 unchanged")
    void getProfile_withRequestId_propagatesItToT07() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(okJson("{}")));

        // WHEN
        mockMvc.perform(asAdmin().header("X-Request-Id", "req-it-4542")).andExpect(status().isOk());

        // THEN
        GATEWAY.verify(getRequestedFor(urlEqualTo(T07_PROFILE_URL))
                .withHeader("X-Request-Id", equalTo("req-it-4542")));
    }

    @Test
    @DisplayName("A 404 of T07 is no profile configured yet: 204 without a body")
    void getProfile_t07Answers404_returns204() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(aResponse().withStatus(404)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"status\":404,\"error\":\"not_found\"}")));

        // WHEN / THEN
        mockMvc.perform(asAdmin())
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("A 403 of T07 is a Backoffice credential problem: 502 in the ErrorApi shape")
    void getProfile_t07Answers403_returns502ErrorApi() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(aResponse().withStatus(403)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"status\":403,\"error\":\"forbidden\"}")));

        // WHEN / THEN
        mockMvc.perform(asAdmin())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("A 401 of T07 renews the service token once and, if T07 still refuses, answers 502 in ErrorApi")
    void getProfile_t07Answers401Twice_renewsTheTokenOnceAndReturns502() throws Exception {
        // GIVEN: a fresh context, so the token is requested and not read from the cache
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(aResponse().withStatus(401)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"status\":401}")));

        // WHEN
        mockMvc.perform(asAdmin())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").exists());

        // THEN: one token for the first call, one renewed after the 401, and no loop
        GATEWAY.verify(2, postRequestedFor(urlEqualTo(TOKEN_URL))
                .withRequestBody(matchingJsonPath("$.scope", equalTo(INSTITUTIONAL_SCOPE))));
        GATEWAY.verify(2, getRequestedFor(urlEqualTo(T07_PROFILE_URL)));
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("After a 401 the retry carries the renewed token and the ADMIN gets the profile")
    void getProfile_t07Answers401ThenAcceptsTheNewToken_returnsTheProfile() throws Exception {
        // GIVEN: the token endpoint hands out an expired token first and a valid one after
        GATEWAY.stubFor(post(urlEqualTo(TOKEN_URL)).inScenario("renewal")
                .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("renewed")
                .willReturn(okJson("{\"access_token\":\"tok-expired\",\"expires_in\":600}")));
        GATEWAY.stubFor(post(urlEqualTo(TOKEN_URL)).inScenario("renewal")
                .whenScenarioStateIs("renewed")
                .willReturn(okJson("{\"access_token\":\"tok-renewed\",\"expires_in\":600}")));
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).withHeader("Authorization", equalTo("Bearer tok-expired"))
                .willReturn(aResponse().withStatus(401)));
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).withHeader("Authorization", equalTo("Bearer tok-renewed"))
                .willReturn(okJson("{\"rubric_version_id\":\"r-1\"}")));

        // WHEN
        mockMvc.perform(asAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rubric_version_id").value("r-1"));

        // THEN
        GATEWAY.verify(2, postRequestedFor(urlEqualTo(TOKEN_URL)));
        GATEWAY.verify(getRequestedFor(urlEqualTo(T07_PROFILE_URL))
                .withHeader("Authorization", equalTo("Bearer tok-renewed")));
    }

    @Test
    @DisplayName("An unavailable T07 answers 503 after the read is retried")
    void getProfile_t07Unavailable_returns503() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(aResponse().withStatus(503)));

        // WHEN
        mockMvc.perform(asAdmin())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));

        // THEN
        GATEWAY.verify(2, getRequestedFor(urlEqualTo(T07_PROFILE_URL)));
    }

    @Test
    @DisplayName("A T07 slower than the read timeout answers 503")
    void getProfile_t07SlowerThanTimeout_returns503() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL)).willReturn(okJson("{}").withFixedDelay(1_500)));

        // WHEN / THEN
        mockMvc.perform(asAdmin()).andExpect(status().isServiceUnavailable());
    }

    @Test
    @DisplayName("A connection reset by T07 answers 503")
    void getProfile_t07ResetsTheConnection_returns503() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_PROFILE_URL))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        // WHEN / THEN
        mockMvc.perform(asAdmin()).andExpect(status().isServiceUnavailable());
    }

    @Test
    @DisplayName("A PROFESSOR is rejected with 403 before any call to T07")
    void getProfile_professor_returns403WithoutCallingT07() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder professor = MockMvcRequestBuilders.get(FACADE_PATH)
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
    void getProfile_withoutIdentity_returns401WithoutCallingT07() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder anonymous = MockMvcRequestBuilders.get(FACADE_PATH);

        // WHEN
        mockMvc.perform(anonymous).andExpect(status().isUnauthorized());

        // THEN
        GATEWAY.verify(0, anyRequestedFor(anyUrl()));
    }
}
