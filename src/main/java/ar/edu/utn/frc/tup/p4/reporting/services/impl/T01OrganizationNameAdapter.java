package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01OrganizationClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01UsersClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.dtos.organization.T01OrganizationDto;
import ar.edu.utn.frc.tup.p4.reporting.services.OrganizationNamePort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Name of an organization read from users-service (T01) through the Gateway
 * with GET /api/users/organizations/{id}. The service token asserts that
 * organization (organization_id of the token request), as T01 compares it
 * with the one of the call. The name is kept for a few minutes and a failed
 * lookup for less, so a report never waits twice for a service that is
 * down. Any failure just leaves the report without a name.
 */
@Slf4j
@Primary
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "reporting.access.t01-organization-name-enabled",
        havingValue = "true")
public class T01OrganizationNameAdapter implements OrganizationNamePort {

    /** Client to T01 with the organization lookup scope, injected by name. */
    private final RestClient t01OrganizationRestClient;

    /** Source of the service tokens, one per organization. */
    private final ServiceTokenProvider tokenProvider;

    /** Route, scope and cache times of the lookup. */
    private final T01OrganizationClientProperties properties;

    /** Base path and token audience of users-service. */
    private final T01UsersClientProperties users;

    /** Source of the instant, so the cache can be tested. */
    private final Clock clock;

    /** Names (or a failure) by organization; expired ones go on write. */
    private final Map<UUID, CachedName> cache = new ConcurrentHashMap<>();

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<String> displayName(final UUID organizationId) {
        if (organizationId == null) {
            return Optional.empty();
        }
        final Instant now = clock.instant();
        final CachedName cached = cache.get(organizationId);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return Optional.ofNullable(cached.name());
        }
        final Optional<String> fresh = fetch(organizationId);
        final Duration keptFor = fresh.isPresent()
                ? properties.getCacheTtl() : properties.getFailureTtl();
        cache.values().removeIf(old -> !old.expiresAt().isAfter(now));
        cache.put(organizationId,
                new CachedName(fresh.orElse(null), now.plus(keptFor)));
        return fresh;
    }

    // Asks T01; any failure is a warning and an empty answer.
    private Optional<String> fetch(final UUID organizationId) {
        try {
            return nameOf(askRenewingTheToken(organizationId));
        } catch (HttpClientErrorException rejected) {
            log.warn("T01 rejected the lookup of organization {} with {}: "
                    + "check the scope {} and the route {}{}; the report "
                    + "has no organization name", organizationId,
                    rejected.getStatusCode().value(), properties.getScope(),
                    users.getBasePath(), properties.getOrganizationPath());
            return Optional.empty();
        } catch (RestClientException unavailable) {
            log.warn("T01 is unavailable for organization {}, the report has"
                    + " no organization name: {}", organizationId,
                    unavailable.getMessage());
            return Optional.empty();
        } catch (ServiceTokenException noToken) {
            log.warn("No service token for T01 ({}), the report has no "
                    + "organization name", noToken.getMessage());
            return Optional.empty();
        }
    }

    // A 401 means the token expired: it is renewed and the call repeated once.
    private T01OrganizationDto askRenewingTheToken(final UUID organizationId) {
        try {
            return ask(organizationId);
        } catch (HttpClientErrorException.Unauthorized expired) {
            tokenProvider.invalidateForOrganization(users.getAudience(),
                    properties.getScope(), organizationId);
            return ask(organizationId);
        }
    }

    private T01OrganizationDto ask(final UUID organizationId) {
        final String token = tokenProvider.tokenForOrganization(
                users.getAudience(), properties.getScope(),
                organizationId);
        return t01OrganizationRestClient.get()
                .uri(properties.getOrganizationPath(), organizationId)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .body(T01OrganizationDto.class);
    }

    // The name users see: the display name, or the name when there is none.
    private static Optional<String> nameOf(final T01OrganizationDto dto) {
        if (dto == null) {
            return Optional.empty();
        }
        if (dto.getDisplayName() != null && !dto.getDisplayName().isBlank()) {
            return Optional.of(dto.getDisplayName().trim());
        }
        if (dto.getName() != null && !dto.getName().isBlank()) {
            return Optional.of(dto.getName().trim());
        }
        return Optional.empty();
    }

    /**
     * A name kept in memory, or null when the lookup failed.
     * @param name the name, or null for a failed lookup
     * @param expiresAt instant from which it is asked again
     */
    private record CachedName(String name, Instant expiresAt) { }
}
