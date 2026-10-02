package ar.edu.utn.frc.tup.p4.common.integration;

import ar.edu.utn.frc.tup.p4.configs.ServiceClientProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests of the client_credentials token provider against a WireMock Gateway (04-T1).
 */
@Tag("unit")
public class ClientCredentialsTokenProviderTest {

    private static final String TOKEN_PATH = "/api/users/public/auth/token";
    private static final String LLM_AUDIENCE = "llm-service";
    private static final String LLM_SCOPE = "llm.calibration.manage";
    private static final String CLIENT_ID = "backoffice-service";
    private static final String CLIENT_SECRET = "test-secret";

    private WireMockServer gateway;
    private MutableClock clock;
    private ServiceClientProperties properties;
    private ClientCredentialsTokenProvider provider;

    @BeforeEach
    void setUp() {
        gateway = new WireMockServer(options().dynamicPort());
        gateway.start();
        clock = new MutableClock(Instant.parse("2026-10-02T12:00:00Z"));
        properties = new ServiceClientProperties();
        properties.setClientId(CLIENT_ID);
        properties.setClientSecret(CLIENT_SECRET);
        provider = newProvider();
    }

    @AfterEach
    void tearDown() {
        gateway.stop();
    }

    private ClientCredentialsTokenProvider newProvider() {
        RestClient gatewayClient = RestClient.builder().baseUrl(gateway.baseUrl()).build();
        return new ClientCredentialsTokenProvider(gatewayClient, properties, new ObjectMapper(), clock);
    }

    private void stubToken(String body) {
        gateway.stubFor(post(urlEqualTo(TOKEN_PATH)).willReturn(okJson(body)));
    }

    @Test
    @DisplayName("tokenFor sends the client_credentials request with the mandatory audience")
    void tokenFor_firstCall_postsClientCredentialsWithAudience() {
        // GIVEN
        stubToken("{\"access_token\":\"tok-1\",\"expires_in\":600}");

        // WHEN
        String token = provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // THEN
        assertEquals("tok-1", token);
        gateway.verify(postRequestedFor(urlEqualTo(TOKEN_PATH))
                .withHeader("Content-Type", containing("application/json"))
                .withRequestBody(equalToJson("""
                        {"clientId":"backoffice-service","clientSecret":"test-secret",
                         "grantType":"client_credentials","scope":"llm.calibration.manage",
                         "audience":"llm-service"}
                        """)));
    }

    @Test
    @DisplayName("tokenFor reuses the cached token before it expires")
    void tokenFor_secondCallBeforeExpiry_reusesCachedToken() {
        // GIVEN
        stubToken("{\"access_token\":\"tok-1\",\"expires_in\":600}");
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);
        clock.advance(Duration.ofSeconds(500));

        // WHEN
        String token = provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // THEN
        assertEquals("tok-1", token);
        gateway.verify(1, postRequestedFor(urlEqualTo(TOKEN_PATH)));
    }

    @Test
    @DisplayName("tokenFor requests a new token once inside the expiry skew")
    void tokenFor_insideExpirySkew_requestsNewToken() {
        // GIVEN
        stubToken("{\"access_token\":\"tok-1\",\"expires_in\":600}");
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);
        clock.advance(Duration.ofSeconds(571));

        // WHEN
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // THEN
        gateway.verify(2, postRequestedFor(urlEqualTo(TOKEN_PATH)));
    }

    @Test
    @DisplayName("tokenFor keeps one token per audience")
    void tokenFor_otherAudience_requestsSeparateToken() {
        // GIVEN
        stubToken("{\"access_token\":\"tok-1\",\"expires_in\":600}");
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // WHEN
        provider.tokenFor("courses-service", "courses.membership.read");

        // THEN
        gateway.verify(2, postRequestedFor(urlEqualTo(TOKEN_PATH)));
        gateway.verify(1, postRequestedFor(urlEqualTo(TOKEN_PATH))
                .withRequestBody(matchingJsonPath("$.audience", equalTo("courses-service"))));
    }

    @Test
    @DisplayName("invalidate makes the next call request a new token")
    void invalidate_cachedToken_requestsNewTokenOnNextCall() {
        // GIVEN
        stubToken("{\"access_token\":\"tok-1\",\"expires_in\":600}");
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // WHEN
        provider.invalidate(LLM_AUDIENCE, LLM_SCOPE);
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // THEN
        gateway.verify(2, postRequestedFor(urlEqualTo(TOKEN_PATH)));
    }

    @Test
    @DisplayName("tokenFor reads a camelCase token response")
    void tokenFor_camelCaseResponse_readsAccessToken() {
        // GIVEN
        stubToken("{\"accessToken\":\"tok-camel\",\"expiresIn\":600}");

        // WHEN
        String token = provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // THEN
        assertEquals("tok-camel", token);
    }

    @Test
    @DisplayName("tokenFor assumes a short lifetime when the expiry is missing")
    void tokenFor_withoutExpiry_usesDefaultLifetime() {
        // GIVEN
        stubToken("{\"access_token\":\"tok-1\"}");
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);
        clock.advance(ClientCredentialsTokenProvider.DEFAULT_TTL);

        // WHEN
        provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE);

        // THEN
        gateway.verify(2, postRequestedFor(urlEqualTo(TOKEN_PATH)));
    }

    @Test
    @DisplayName("tokenFor maps a refusal of the token endpoint to 502")
    void tokenFor_endpointRefuses_throwsBadGateway() {
        // GIVEN
        gateway.stubFor(post(urlEqualTo(TOKEN_PATH)).willReturn(aResponse().withStatus(400)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"invalid-audience\",\"status\":400}")));

        // WHEN
        ServiceTokenException failure = assertThrows(ServiceTokenException.class,
                () -> provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, failure.getStatusCode());
    }

    @Test
    @DisplayName("tokenFor maps an answer without token to 502")
    void tokenFor_answerWithoutToken_throwsBadGateway() {
        // GIVEN
        stubToken("{\"expires_in\":600}");

        // WHEN
        ServiceTokenException failure = assertThrows(ServiceTokenException.class,
                () -> provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, failure.getStatusCode());
    }

    @Test
    @DisplayName("tokenFor maps a body that is not JSON to 502")
    void tokenFor_answerNotJson_throwsBadGateway() {
        // GIVEN
        gateway.stubFor(post(urlEqualTo(TOKEN_PATH)).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json").withBody("not-json")));

        // WHEN
        ServiceTokenException failure = assertThrows(ServiceTokenException.class,
                () -> provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, failure.getStatusCode());
    }

    @Test
    @DisplayName("tokenFor maps an unreachable identity service to 503")
    void tokenFor_connectionReset_throwsServiceUnavailable() {
        // GIVEN
        gateway.stubFor(post(urlEqualTo(TOKEN_PATH))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        // WHEN
        ServiceTokenException failure = assertThrows(ServiceTokenException.class,
                () -> provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE));

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failure.getStatusCode());
    }

    @Test
    @DisplayName("tokenFor fails with 503 without calling the Gateway when the secret is missing")
    void tokenFor_secretNotProvisioned_throwsServiceUnavailableWithoutCall() {
        // GIVEN
        properties.setClientSecret("");

        // WHEN
        ServiceTokenException failure = assertThrows(ServiceTokenException.class,
                () -> provider.tokenFor(LLM_AUDIENCE, LLM_SCOPE));

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failure.getStatusCode());
        gateway.verify(0, postRequestedFor(urlEqualTo(TOKEN_PATH)));
    }

    @Test
    @DisplayName("isProvisioned is true only with both the client id and the secret")
    void isProvisioned_idAndSecret_dependsOnBoth() {
        // GIVEN
        boolean withBoth = provider.isProvisioned();
        properties.setClientId(" ");

        // WHEN
        boolean withoutId = provider.isProvisioned();

        // THEN
        assertTrue(withBoth);
        assertFalse(withoutId);
    }

    /** Clock the tests move forward to expire cached tokens. */
    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
