package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.GitIntegrationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.ResolvedGitIntegrationDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GitInstallationFlow;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegration;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationIdempotency;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationScope;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationStatus;
import ar.edu.utn.frc.tup.p4.administration.entities.GitProvider;
import ar.edu.utn.frc.tup.p4.administration.repositories.GitInstallationFlowRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GitIntegrationIdempotencyRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GitIntegrationRepository;
import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.regex.Pattern;

/**
 * Global Git integration (issue #199): installation flow, callback, switch and
 * M2M resolution. Secrets never reach this class, and neither the state nor the
 * callback query string are written to the logs.
 */
@Service
@RequiredArgsConstructor
public class GitIntegrationServiceImpl implements GitIntegrationService {

    /** Message for every failure of the state, so it does not reveal which one it was. */
    private static final String INVALID_STATE_MESSAGE =
            "The installation state is invalid, expired or already used";

    /** Time to live of an Idempotency-Key. */
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);

    /** Digits of a GitHub installation id; the upper bound keeps it inside a long. */
    private static final Pattern INSTALLATION_ID_PATTERN = Pattern.compile("\\d{1,18}");

    /** Installation flows. */
    private final GitInstallationFlowRepository flowRepository;

    /** Consolidated integrations. */
    private final GitIntegrationRepository integrationRepository;

    /** Idempotency keys of the switch. */
    private final GitIntegrationIdempotencyRepository idempotencyRepository;

    /** State generation and hashing. */
    private final InstallationStateCodec stateCodec;

    /** Non-secret settings. */
    private final GitIntegrationProperties properties;

    /** Source of time. */
    private final Clock clock;

    /**
     * Creates a pending flow keeping only the hash of a random single-use state, and
     * builds the GitHub authorization URL that carries the plain state.
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public StartInstallationResponseDto startInstallation(StartInstallationRequestDto request, String actorId) {
        if (!StringUtils.hasText(properties.getAppSlug())) {
            throw new BackofficeException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The GitHub App is not configured for this environment");
        }
        Instant now = now();
        flowRepository.expirePendingFlows(GitIntegrationScope.GLOBAL_REPOSITORY, now);
        if (flowRepository.existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(
                GitIntegrationScope.GLOBAL_REPOSITORY, now)) {
            throw new BusinessConflictException("There is already a pending installation for the global repository");
        }
        String state = stateCodec.generate();
        Instant expiresAt = now.plus(properties.getStateTtl());
        try {
            flowRepository.saveAndFlush(GitInstallationFlow.builder()
                    .integrationScope(GitIntegrationScope.GLOBAL_REPOSITORY)
                    .requestedOrganization(request.getOrganization())
                    .stateHash(stateCodec.hash(state))
                    .requestedBy(actorId)
                    .expiresAt(expiresAt)
                    .build());
        } catch (DataIntegrityViolationException concurrentFlow) {
            throw new BusinessConflictException(
                    "There is already a pending installation for the global repository", concurrentFlow);
        }
        return StartInstallationResponseDto.builder()
                .authorizationUrl(buildAuthorizationUrl(state))
                .expiresAt(expiresAt)
                .build();
    }

    /**
     * Consumes the state atomically without an installation id.
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void cancelInstallation(String state) {
        if (!StringUtils.hasText(state)) {
            throw new BusinessConflictException(INVALID_STATE_MESSAGE);
        }
        String stateHash = stateCodec.hash(state);
        Instant now = now();
        if (flowRepository.cancel(stateHash, now) == 0) {
            throw new BusinessConflictException(INVALID_STATE_MESSAGE);
        }
    }

    /**
     * Consumes the state atomically and, in the same transaction, creates or updates
     * the single integration. Any invalid, expired or used state changes nothing.
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void completeInstallation(String installationId, String state) {
        Long parsedInstallationId = parseInstallationId(installationId);
        String stateHash = stateCodec.hash(state);
        Instant now = now();
        GitInstallationFlow flow = flowRepository.findByStateHash(stateHash)
                .orElseThrow(() -> new BusinessConflictException(INVALID_STATE_MESSAGE));
        // The conditional update is the authorization: it matches once, so a replay,
        // an expired state or a concurrent callback consume nothing and change nothing.
        if (flowRepository.consume(stateHash, parsedInstallationId, now) == 0) {
            throw new BusinessConflictException(INVALID_STATE_MESSAGE);
        }
        GitIntegration integration = integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)
                .orElseGet(() -> newIntegration(flow, now));
        integration.setProvider(GitProvider.GITHUB);
        integration.setOrganization(flow.getRequestedOrganization());
        integration.setApiBaseUrl(properties.getApiBaseUrl());
        integration.setInstallationId(parsedInstallationId);
        integration.setStatus(GitIntegrationStatus.ACTIVE);
        integration.setUpdatedBy(flow.getRequestedBy());
        integration.setUpdatedAt(now);
        integrationRepository.save(integration);
    }

    /**
     * Reads the administrative view of the integration.
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public GitIntegrationResponseDto find() {
        return toResponse(loadIntegration());
    }

    /**
     * Changes only the switch. The Idempotency-Key is checked against the hash of the
     * request, so the same key with another body is a conflict.
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public GitIntegrationResponseDto updateEnabled(boolean enabled, String idempotencyKey, String actorId) {
        if (!StringUtils.hasText(idempotencyKey) || idempotencyKey.length() > GitIntegrationIdempotency.ID_MAX_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key is missing or too long");
        }
        Instant now = now();
        String requestHash = stateCodec.hash("enabled=" + enabled);
        GitIntegrationIdempotency cached = idempotencyRepository.findById(idempotencyKey)
                .filter(entry -> entry.getCreatedAt().plus(IDEMPOTENCY_TTL).isAfter(now))
                .orElse(null);
        if (cached != null) {
            if (!cached.getRequestHash().equals(requestHash)) {
                throw new BusinessConflictException("The Idempotency-Key was already used with a different request");
            }
            // The key identifies the operation: a replay answers with the current state.
            return toResponse(loadIntegration());
        }
        GitIntegration integration = loadIntegration();
        if (enabled && integration.getStatus() != GitIntegrationStatus.ACTIVE) {
            throw new BusinessConflictException("The integration is not ACTIVE, so it cannot be enabled");
        }
        if (integration.isEnabled() != enabled) {
            integration.setEnabled(enabled);
            integration.setUpdatedBy(actorId);
            integration.setUpdatedAt(now);
            integration = integrationRepository.saveAndFlush(integration);
        }
        GitIntegrationResponseDto response = toResponse(integration);
        idempotencyRepository.save(GitIntegrationIdempotency.builder()
                .id(idempotencyKey)
                .requestHash(requestHash)
                .createdAt(now)
                .build());
        return response;
    }

    /**
     * Resolves the technical view for Practicos, only when ACTIVE and enabled.
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public ResolvedGitIntegrationDto resolve() {
        GitIntegration integration = loadIntegration();
        if (integration.getStatus() != GitIntegrationStatus.ACTIVE || !integration.isEnabled()) {
            throw new BusinessConflictException("The global Git integration is not ready to operate");
        }
        return ResolvedGitIntegrationDto.builder()
                .provider(integration.getProvider().name())
                .organization(integration.getOrganization())
                .apiBaseUrl(integration.getApiBaseUrl())
                .installationId(integration.getInstallationId())
                .build();
    }

    private GitIntegration loadIntegration() {
        return integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)
                .orElseThrow(() -> new ResourceNotFoundException("The global Git integration is not configured"));
    }

    private GitIntegration newIntegration(GitInstallationFlow flow, Instant now) {
        return GitIntegration.builder()
                .scope(GitIntegrationScope.GLOBAL_REPOSITORY)
                .enabled(true)
                .createdBy(flow.getRequestedBy())
                .createdAt(now)
                .build();
    }

    private Long parseInstallationId(String installationId) {
        if (installationId != null && INSTALLATION_ID_PATTERN.matcher(installationId).matches()) {
            long parsed = Long.parseLong(installationId);
            if (parsed > 0) {
                return parsed;
            }
        }
        // The value is not echoed back.
        throw new BackofficeException(HttpStatus.BAD_REQUEST, "installation_id must be a positive number");
    }

    private String buildAuthorizationUrl(String state) {
        return UriComponentsBuilder.fromUriString(properties.getInstallBaseUrl())
                .pathSegment("apps", properties.getAppSlug(), "installations", "new")
                .queryParam("state", state)
                .build()
                .toUriString();
    }

    private GitIntegrationResponseDto toResponse(GitIntegration integration) {
        return GitIntegrationResponseDto.builder()
                .provider(integration.getProvider().name())
                .organization(integration.getOrganization())
                .apiBaseUrl(integration.getApiBaseUrl())
                .installationId(integration.getInstallationId())
                .enabled(integration.isEnabled())
                .status(integration.getStatus().name())
                .updatedAt(integration.getUpdatedAt())
                .build();
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }
}
