package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01OrganizationClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01OrganizationRestClientFactory;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01UsersClientProperties;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests of the organization name read from users-service (T01) against a
 * WireMock Gateway: route, service token, display name or name, the cache
 * and the answer to every kind of failure.
 */
@Tag("unit")
@DisplayName("T01OrganizationNameAdapter")
class T01OrganizationNameAdapterTest {

    private static final UUID ORGANIZATION_ID =
            UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final String AUDIENCE = "users-service";
    private static final String SCOPE = "users.organizations.read";
    private static final String URL = "/api/users/organizations/" + ORGANIZATION_ID;
    private static final String FULL_BODY = "{\"id\":\"" + ORGANIZATION_ID
            + "\",\"slug\":\"tup\",\"name\":\"Tecnológica Universitaria\","
            + "\"display_name\":\"TUP\",\"status\":\"ACTIVE\"}";

    private WireMockServer gateway;
    private ServiceTokenProvider tokenProvider;
    private T01OrganizationClientProperties properties;
    private T01UsersClientProperties users;
    private MutableClock clock;
    private T01OrganizationNameAdapter adapter;

    @BeforeEach
    void setUp() {
        gateway = new WireMockServer(options().dynamicPort());
        gateway.start();
        tokenProvider = mock(ServiceTokenProvider.class);
        when(tokenProvider.tokenForOrganization(AUDIENCE, SCOPE, ORGANIZATION_ID)).thenReturn("tok-1");
        properties = new T01OrganizationClientProperties();
        users = new T01UsersClientProperties();
        users.setRetryBackoffMs(1);
        users.setMaxReadAttempts(1);
        clock = new MutableClock(Instant.parse("2026-11-04T12:00:00Z"));
        RestClient client = T01OrganizationRestClientFactory.create(
                RestClient.builder(), gateway.baseUrl(), users);
        adapter = new T01OrganizationNameAdapter(client, tokenProvider, properties, users, clock);
    }

    @AfterEach
    void tearDown() {
        gateway.stop();
    }

    @Test
    @DisplayName("It asks the route of the organization with the service token and prefers the display name")
    void displayName_organizationWithDisplayName_returnsItAndSendsTheToken() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(okJson(FULL_BODY)));

        // WHEN
        Optional<String> name = adapter.displayName(ORGANIZATION_ID);

        // THEN
        assertEquals(Optional.of("TUP"), name);
        gateway.verify(getRequestedFor(urlEqualTo(URL))
                .withHeader("Authorization", equalTo("Bearer tok-1")));
    }

    @Test
    @DisplayName("It falls back to the name when the display name is null or blank")
    void displayName_noDisplayName_returnsTheName() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(okJson(
                "{\"id\":\"x\",\"name\":\" Tecnológica Universitaria \",\"display_name\":\"  \"}")));

        // WHEN / THEN
        assertEquals(Optional.of("Tecnológica Universitaria"), adapter.displayName(ORGANIZATION_ID));
    }

    @Test
    @DisplayName("It answers empty when the answer carries no usable name")
    void displayName_answerWithoutNames_returnsEmpty() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(okJson("{\"id\":\"x\",\"status\":\"ACTIVE\"}")));

        // WHEN / THEN
        assertEquals(Optional.empty(), adapter.displayName(ORGANIZATION_ID));
    }

    @Test
    @DisplayName("It answers empty without calling T01 when there is no organization")
    void displayName_nullOrganization_returnsEmptyWithoutACall() {
        // GIVEN / WHEN / THEN
        assertEquals(Optional.empty(), adapter.displayName(null));
        assertEquals(0, gateway.getAllServeEvents().size());
    }

    @Test
    @DisplayName("It keeps the name for the cache time and asks again when it passes")
    void displayName_secondCall_usesTheCacheUntilItExpires() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(okJson(FULL_BODY)));

        // WHEN
        adapter.displayName(ORGANIZATION_ID);
        clock.advance(properties.getCacheTtl().minusSeconds(1));
        adapter.displayName(ORGANIZATION_ID);

        // THEN: one call so far; after the TTL the name is asked again
        assertEquals(1, gateway.getAllServeEvents().size());
        clock.advance(Duration.ofSeconds(2));
        adapter.displayName(ORGANIZATION_ID);
        assertEquals(2, gateway.getAllServeEvents().size());
    }

    @Test
    @DisplayName("A 404 gives no name and is not asked again until the failure time passes")
    void displayName_notFound_returnsEmptyAndRemembersTheFailure() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(aResponse().withStatus(404)));

        // WHEN
        Optional<String> first = adapter.displayName(ORGANIZATION_ID);
        Optional<String> second = adapter.displayName(ORGANIZATION_ID);

        // THEN
        assertEquals(Optional.empty(), first);
        assertEquals(Optional.empty(), second);
        assertEquals(1, gateway.getAllServeEvents().size());
        clock.advance(properties.getFailureTtl().plusSeconds(1));
        adapter.displayName(ORGANIZATION_ID);
        assertEquals(2, gateway.getAllServeEvents().size());
    }

    @Test
    @DisplayName("A 401 renews the token of that organization once and repeats the call")
    void displayName_expiredToken_renewsTheTokenOnceAndSucceeds() {
        // GIVEN
        when(tokenProvider.tokenForOrganization(AUDIENCE, SCOPE, ORGANIZATION_ID)).thenReturn("old", "new");
        gateway.stubFor(get(urlEqualTo(URL)).inScenario("renew").whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(401)).willSetStateTo("renewed"));
        gateway.stubFor(get(urlEqualTo(URL)).inScenario("renew").whenScenarioStateIs("renewed")
                .willReturn(okJson(FULL_BODY)));

        // WHEN
        Optional<String> name = adapter.displayName(ORGANIZATION_ID);

        // THEN
        assertEquals(Optional.of("TUP"), name);
        verify(tokenProvider).invalidateForOrganization(AUDIENCE, SCOPE, ORGANIZATION_ID);
        gateway.verify(getRequestedFor(urlEqualTo(URL)).withHeader("Authorization", equalTo("Bearer old")));
        gateway.verify(getRequestedFor(urlEqualTo(URL)).withHeader("Authorization", equalTo("Bearer new")));
    }

    @Test
    @DisplayName("A token refused twice gives no name and is not retried again")
    void displayName_tokenRefusedTwice_returnsEmpty() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(aResponse().withStatus(401)));

        // WHEN
        Optional<String> name = adapter.displayName(ORGANIZATION_ID);

        // THEN
        assertEquals(Optional.empty(), name);
        assertEquals(2, gateway.getAllServeEvents().size());
    }

    @Test
    @DisplayName("A 403 (scope not granted yet) gives no name instead of failing")
    void displayName_forbidden_returnsEmpty() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(aResponse().withStatus(403)));

        // WHEN / THEN
        assertEquals(Optional.empty(), adapter.displayName(ORGANIZATION_ID));
    }

    @Test
    @DisplayName("A 5xx gives no name instead of failing")
    void displayName_serverError_returnsEmpty() {
        // GIVEN
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(aResponse().withStatus(503)));

        // WHEN / THEN
        assertEquals(Optional.empty(), adapter.displayName(ORGANIZATION_ID));
    }

    @Test
    @DisplayName("An unreachable Gateway gives no name instead of failing")
    void displayName_gatewayDown_returnsEmpty() {
        // GIVEN
        gateway.stop();

        // WHEN / THEN
        assertEquals(Optional.empty(), adapter.displayName(ORGANIZATION_ID));
    }

    @Test
    @DisplayName("Without a service token it gives no name and does not call T01")
    void displayName_noServiceToken_returnsEmptyWithoutACall() {
        // GIVEN
        when(tokenProvider.tokenForOrganization(AUDIENCE, SCOPE, ORGANIZATION_ID))
                .thenThrow(new ServiceTokenException(HttpStatus.BAD_GATEWAY, "no token", null));

        // WHEN / THEN
        assertEquals(Optional.empty(), adapter.displayName(ORGANIZATION_ID));
        assertEquals(0, gateway.getAllServeEvents().size());
    }

    @Test
    @DisplayName("Two organizations get their own name, each with the token of its own organization")
    void displayName_twoOrganizations_eachGetsItsOwnNameAndToken() {
        // GIVEN
        UUID other = UUID.fromString("20000000-0000-4000-8000-000000000002");
        when(tokenProvider.tokenForOrganization(AUDIENCE, SCOPE, other)).thenReturn("tok-2");
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(okJson(FULL_BODY)));
        gateway.stubFor(get(urlEqualTo("/api/users/organizations/" + other))
                .willReturn(okJson("{\"id\":\"" + other + "\",\"name\":\"Otra\",\"display_name\":\"OTRA\"}")));

        // WHEN
        Optional<String> first = adapter.displayName(ORGANIZATION_ID);
        Optional<String> second = adapter.displayName(other);

        // THEN
        assertEquals(Optional.of("TUP"), first);
        assertEquals(Optional.of("OTRA"), second);
        gateway.verify(getRequestedFor(urlEqualTo(URL)).withHeader("Authorization", equalTo("Bearer tok-1")));
        gateway.verify(getRequestedFor(urlEqualTo("/api/users/organizations/" + other))
                .withHeader("Authorization", equalTo("Bearer tok-2")));
    }

    @Test
    @DisplayName("A 401 of one organization renews only its own token, not the one of another")
    void displayName_expiredTokenOfOneOrganization_doesNotInvalidateTheOther() {
        // GIVEN
        UUID other = UUID.fromString("20000000-0000-4000-8000-000000000002");
        when(tokenProvider.tokenForOrganization(AUDIENCE, SCOPE, other)).thenReturn("tok-2");
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(okJson(FULL_BODY)));
        gateway.stubFor(get(urlEqualTo("/api/users/organizations/" + other))
                .willReturn(aResponse().withStatus(401)));

        // WHEN
        Optional<String> first = adapter.displayName(ORGANIZATION_ID);
        Optional<String> second = adapter.displayName(other);

        // THEN
        assertEquals(Optional.of("TUP"), first);
        assertEquals(Optional.empty(), second);
        verify(tokenProvider).invalidateForOrganization(AUDIENCE, SCOPE, other);
        verify(tokenProvider, never()).invalidateForOrganization(AUDIENCE, SCOPE, ORGANIZATION_ID);
    }

    @Test
    @DisplayName("Expired entries leave the cache when another organization is written")
    void displayName_afterTheTtl_dropsTheExpiredEntries() {
        // GIVEN
        UUID other = UUID.fromString("20000000-0000-4000-8000-000000000002");
        when(tokenProvider.tokenForOrganization(AUDIENCE, SCOPE, other)).thenReturn("tok-2");
        gateway.stubFor(get(urlEqualTo(URL)).willReturn(okJson(FULL_BODY)));
        gateway.stubFor(get(urlEqualTo("/api/users/organizations/" + other)).willReturn(okJson(FULL_BODY)));
        adapter.displayName(ORGANIZATION_ID);
        clock.advance(properties.getCacheTtl().plusSeconds(1));

        // WHEN
        adapter.displayName(other);

        // THEN: only the fresh entry is kept
        Map<?, ?> cache = (Map<?, ?>) ReflectionTestUtils.getField(adapter, "cache");
        assertEquals(1, cache.size());
        assertEquals(true, cache.containsKey(other));
    }

    /** A clock the test moves by hand. */
    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(final Instant start) {
            this.now = start;
        }

        void advance(final Duration amount) {
            now = now.plus(amount);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(final ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
