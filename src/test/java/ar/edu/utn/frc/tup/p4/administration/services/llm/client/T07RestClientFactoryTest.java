package ar.edu.utn.frc.tup.p4.administration.services.llm.client;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientProperties;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests of the RestClient to T07 admin endpoints against a WireMock Gateway (04-T1):
 * admin prefix, service token, X-Request-Id, retry of reads only and timeouts.
 */
@Tag("unit")
public class T07RestClientFactoryTest {

    private static final String AUDIENCE = "llm-service";
    private static final String SCOPE = "llm.calibration.manage";
    private static final String MODELS_URL = "/api/llm/admin/models";
    private static final String ACTIVATE_URL = "/api/llm/admin/models/m-1/activate";
    private static final String REQUEST_ID_PATTERN = "[A-Za-z0-9._-]{1,64}";

    private WireMockServer gateway;
    private ServiceTokenProvider tokenProvider;
    private T07ClientProperties properties;

    @BeforeEach
    void setUp() {
        gateway = new WireMockServer(options().dynamicPort());
        gateway.start();
        tokenProvider = mock(ServiceTokenProvider.class);
        when(tokenProvider.tokenFor(AUDIENCE, SCOPE)).thenReturn("tok-1");
        properties = new T07ClientProperties();
        properties.setRetryBackoffMs(0);
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        gateway.stop();
        MDC.clear();
    }

    private RestClient newClient() {
        return T07RestClientFactory.create(RestClient.builder(), gateway.baseUrl() + "/", properties, tokenProvider);
    }

    @Test
    @DisplayName("A read goes to the admin prefix with the service token and the incoming X-Request-Id")
    void get_withIncomingRequestId_sendsTokenAndRequestIdUnderAdminPrefix() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).willReturn(okJson("[]")));
        MDC.put(GatewayAuthenticationFilter.MDC_REQUEST_ID, "req-123");

        // WHEN
        String body = newClient().get().uri("/models").retrieve().body(String.class);

        // THEN
        assertEquals("[]", body);
        gateway.verify(getRequestedFor(urlEqualTo(MODELS_URL))
                .withHeader("Authorization", equalTo("Bearer tok-1"))
                .withHeader(GatewayAuthenticationFilter.HEADER_REQUEST_ID, equalTo("req-123")));
    }

    @Test
    @DisplayName("A call without incoming request (job or consumer) gets a well-formed X-Request-Id")
    void get_withoutIncomingRequestId_generatesWellFormedRequestId() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).willReturn(okJson("[]")));

        // WHEN
        newClient().get().uri("/models").retrieve().toBodilessEntity();

        // THEN
        gateway.verify(getRequestedFor(urlEqualTo(MODELS_URL))
                .withHeader(GatewayAuthenticationFilter.HEADER_REQUEST_ID, matching(REQUEST_ID_PATTERN)));
    }

    @Test
    @DisplayName("A read answered 503 is retried once and succeeds")
    void get_firstAttemptUnavailable_retriesAndSucceeds() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).inScenario("busy")
                .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("recovered")
                .willReturn(aResponse().withStatus(503)));
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).inScenario("busy")
                .whenScenarioStateIs("recovered").willReturn(okJson("[]")));

        // WHEN
        String body = newClient().get().uri("/models").retrieve().body(String.class);

        // THEN
        assertEquals("[]", body);
        gateway.verify(2, getRequestedFor(urlEqualTo(MODELS_URL)));
    }

    @Test
    @DisplayName("A read that fails at the connection level is retried once")
    void get_firstAttemptConnectionReset_retriesAndSucceeds() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).inScenario("reset")
                .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("recovered")
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).inScenario("reset")
                .whenScenarioStateIs("recovered").willReturn(okJson("[]")));

        // WHEN
        String body = newClient().get().uri("/models").retrieve().body(String.class);

        // THEN
        assertEquals("[]", body);
        gateway.verify(2, getRequestedFor(urlEqualTo(MODELS_URL)));
    }

    @Test
    @DisplayName("A read stops after the configured attempts and surfaces the 503")
    void get_alwaysUnavailable_stopsAfterMaxAttempts() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).willReturn(aResponse().withStatus(503)));
        RestClient client = newClient();

        // WHEN
        assertThrows(HttpServerErrorException.class, () -> client.get().uri("/models").retrieve().toBodilessEntity());

        // THEN
        gateway.verify(properties.getMaxReadAttempts(), getRequestedFor(urlEqualTo(MODELS_URL)));
    }

    @Test
    @DisplayName("A write answered 503 is never retried")
    void post_unavailable_isNotRetried() {
        // GIVEN
        gateway.stubFor(post(urlEqualTo(ACTIVATE_URL)).willReturn(aResponse().withStatus(503)));
        RestClient client = newClient();

        // WHEN
        assertThrows(HttpServerErrorException.class,
                () -> client.post().uri("/models/m-1/activate").retrieve().toBodilessEntity());

        // THEN
        gateway.verify(1, postRequestedFor(urlEqualTo(ACTIVATE_URL)));
    }

    @Test
    @DisplayName("A 401 renews the service token once and repeats the call")
    void get_peerRejectsExpiredToken_renewsTokenOnceAndRepeats() {
        // GIVEN
        when(tokenProvider.tokenFor(AUDIENCE, SCOPE)).thenReturn("tok-old", "tok-new");
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).withHeader("Authorization", equalTo("Bearer tok-old"))
                .willReturn(aResponse().withStatus(401)));
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).withHeader("Authorization", equalTo("Bearer tok-new"))
                .willReturn(okJson("[]")));

        // WHEN
        String body = newClient().get().uri("/models").retrieve().body(String.class);

        // THEN
        assertEquals("[]", body);
        verify(tokenProvider).invalidate(AUDIENCE, SCOPE);
        gateway.verify(2, getRequestedFor(urlEqualTo(MODELS_URL)));
    }

    @Test
    @DisplayName("A second 401 is surfaced without looping")
    void get_peerRejectsRenewedToken_doesNotLoop() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).willReturn(aResponse().withStatus(401)));
        RestClient client = newClient();

        // WHEN
        assertThrows(HttpClientErrorException.class,
                () -> client.get().uri("/models").retrieve().toBodilessEntity());

        // THEN
        verify(tokenProvider, times(1)).invalidate(AUDIENCE, SCOPE);
        gateway.verify(2, getRequestedFor(urlEqualTo(MODELS_URL)));
    }

    @Test
    @DisplayName("A 403 is not answered by renewing the token")
    void get_peerForbids_doesNotRenewToken() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).willReturn(aResponse().withStatus(403)));
        RestClient client = newClient();

        // WHEN
        assertThrows(HttpClientErrorException.class,
                () -> client.get().uri("/models").retrieve().toBodilessEntity());

        // THEN
        verify(tokenProvider, never()).invalidate(AUDIENCE, SCOPE);
        gateway.verify(1, getRequestedFor(urlEqualTo(MODELS_URL)));
    }

    @Test
    @DisplayName("A peer slower than the read timeout fails with ResourceAccessException")
    void get_peerSlowerThanReadTimeout_throwsResourceAccessException() {
        // GIVEN
        properties.setReadTimeoutMs(200);
        properties.setMaxReadAttempts(1);
        gateway.stubFor(get(urlEqualTo(MODELS_URL)).willReturn(ok().withFixedDelay(1_000)));
        RestClient client = newClient();

        // WHEN / THEN
        assertThrows(ResourceAccessException.class, () -> client.get().uri("/models").retrieve().toBodilessEntity());
    }
}
