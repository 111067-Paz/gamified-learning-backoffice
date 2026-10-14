package ar.edu.utn.frc.tup.p4.administration.controllers.llm.calibration;

import ar.edu.utn.frc.tup.p4.administration.services.llm.client.DelegatedUserInterceptor;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

/**
 * Shared scaffolding of the end-to-end tests of the T07 facades (HU06 and HU07,
 * 06-T5): the full Spring context with the real T07 client switched on, and one
 * WireMock that plays the Gateway, the token endpoint and llm-service. After
 * each test, every call that reached llm-service must carry the ADMIN as
 * X-Delegated-User (contract C1), unless the test expects otherwise. Every
 * subclass uses the same properties, so they share one cached context and one
 * WireMock; the server is stopped when the JVM exits, never after a single
 * class, or the next class would find it down.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "app.integration.t07.enabled=true",
        "app.integration.t07.read-timeout-ms=500",
        "app.integration.t07.retry-backoff-ms=0",
        "app.integration.service-client.client-id=backoffice-service",
        "app.integration.service-client.client-secret=it-secret"
})
abstract class T07WireMockIntegrationTestBase {

    /** Token endpoint of the Gateway (client_credentials). */
    protected static final String TOKEN_URL = "/api/users/public/auth/token";

    /** Token the WireMock issues to the Backoffice. */
    protected static final String SERVICE_TOKEN = "it-service-token";

    /** Scope T07 requires for /admin/institutional-calibration/**. */
    protected static final String INSTITUTIONAL_SCOPE = "llm.institutional-calibration.manage";

    /** Scope T07 requires for the rest of /admin/** (credentials, models). */
    protected static final String GOLDEN_SET_SCOPE = "llm.golden-set.manage";

    /** Id (the JWT sub, a UUID) the Gateway sends for the ADMIN of the tests. */
    protected static final String ADMIN_ID = "3f2c1a9e-7b4d-4e8a-9c21-5d6f0a1b2c3d";

    /** Id the Gateway sends for the PROFESSOR of the tests. */
    protected static final String PROFESSOR_ID = "8b6e4d2c-1a3f-4c5e-9d7b-0f2a4c6e8a1b";

    /** Paths of llm-service behind the Gateway; the token endpoint is not one of them. */
    private static final String T07_PATHS = "/api/llm/.*";

    /** Gateway, token endpoint and llm-service, shared by every subclass. */
    protected static final WireMockServer GATEWAY = startGateway();

    @Autowired
    private WebApplicationContext webApplicationContext;

    /** MockMvc over the full context, with the Spring Security filter chain. */
    protected MockMvc mockMvc;

    /** Delegated user every call to llm-service must carry; null when none may carry one. */
    private String expectedDelegatedUser;

    private static WireMockServer startGateway() {
        WireMockServer server = new WireMockServer(options().dynamicPort());
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        return server;
    }

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        registry.add("app.integration.gateway.base-url", GATEWAY::baseUrl);
    }

    @BeforeEach
    void setUpGateway() {
        GATEWAY.resetAll();
        GATEWAY.stubFor(post(urlEqualTo(TOKEN_URL))
                .willReturn(okJson("{\"access_token\":\"" + SERVICE_TOKEN + "\",\"expires_in\":600}")));
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        expectedDelegatedUser = ADMIN_ID;
    }

    /**
     * Checks that every call that reached llm-service, retries and calls with a
     * renewed token included, carried the expected X-Delegated-User (the ADMIN
     * unless the test says otherwise), or none when no delegated user is expected.
     */
    @AfterEach
    void assertEveryT07CallCarriesTheExpectedDelegatedUser() {
        List<LoggedRequest> t07Calls = GATEWAY.findAll(anyRequestedFor(urlPathMatching(T07_PATHS)));
        for (LoggedRequest call : t07Calls) {
            assertEquals(expectedDelegatedUser, call.getHeader(DelegatedUserInterceptor.HEADER_DELEGATED_USER),
                    "X-Delegated-User of " + call.getMethod() + " " + call.getUrl());
        }
    }

    /**
     * Sets the delegated user the calls of this test must carry.
     *
     * @param userId the expected X-Delegated-User
     */
    protected void expectDelegatedUser(String userId) {
        expectedDelegatedUser = userId;
    }

    /** Requires that no call of this test to llm-service carries X-Delegated-User. */
    protected void expectUndelegatedCalls() {
        expectedDelegatedUser = null;
    }

    /**
     * Adds the Gateway headers of an ADMIN user.
     *
     * @param request the request to the facade
     * @return the same request, as an ADMIN
     */
    protected static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request
                .header("X-Principal-Type", "user")
                .header("X-User-Id", ADMIN_ID)
                .header("X-User-Roles", "ADMIN");
    }

    /**
     * Adds the Gateway headers of a PROFESSOR user.
     *
     * @param request the request to the facade
     * @return the same request, as a PROFESSOR
     */
    protected static MockHttpServletRequestBuilder asProfessor(MockHttpServletRequestBuilder request) {
        return request
                .header("X-Principal-Type", "user")
                .header("X-User-Id", PROFESSOR_ID)
                .header("X-User-Roles", "PROFESSOR");
    }

    /** Checks that nothing reached the WireMock, not even the token request. */
    protected static void assertT07NeverCalled() {
        GATEWAY.verify(0, anyRequestedFor(anyUrl()));
    }
}
