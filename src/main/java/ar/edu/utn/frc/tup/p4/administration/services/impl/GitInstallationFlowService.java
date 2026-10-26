package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.GitInstallationFlow;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationScope;
import ar.edu.utn.frc.tup.p4.administration.repositories.GitInstallationFlowRepository;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Transactional lifecycle of the single-use installation state. It keeps the
 * state hash, the pending check, the installation id binding and the atomic
 * consume in one place, so the orchestration service never needs to trust a
 * browser supplied id or a manually requested organization.
 */
@Service
@RequiredArgsConstructor
public class GitInstallationFlowService {

    /** Message for every failure of the state, so it does not reveal which one it was. */
    public static final String INVALID_STATE_MESSAGE =
            "The installation state is invalid, expired or already used";

    /** Message for a second simultaneous flow of the global scope. */
    public static final String PENDING_FLOW_MESSAGE =
            "There is already a pending installation for the global repository";

    /** The only scope of this integration. */
    private static final GitIntegrationScope GLOBAL_SCOPE = GitIntegrationScope.GLOBAL_REPOSITORY;

    /** Installation flows. */
    private final GitInstallationFlowRepository flowRepository;

    /** State generation, hashing and format validation. */
    private final InstallationStateCodec stateCodec;

    /** Non-secret settings, including the state lifetime. */
    private final GitIntegrationProperties properties;

    /** Source of time. */
    private final Clock clock;

    /**
     * Creates a pending flow with a fresh single-use state.
     * @param requestedBy administrator that started the flow
     * @return the plain state and its expiration
     */
    @Transactional
    public StartResult start(String requestedBy) {
        Instant now = now();
        flowRepository.expirePendingFlows(GLOBAL_SCOPE, now);
        if (flowRepository.existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(GLOBAL_SCOPE, now)) {
            throw new BusinessConflictException(PENDING_FLOW_MESSAGE);
        }
        String state = stateCodec.generate();
        Instant expiresAt = now.plus(properties.getStateTtl());
        try {
            flowRepository.saveAndFlush(GitInstallationFlow.builder()
                    .integrationScope(GLOBAL_SCOPE)
                    .stateHash(stateCodec.hash(state))
                    .requestedBy(requestedBy)
                    .expiresAt(expiresAt)
                    .build());
        } catch (DataIntegrityViolationException concurrentFlow) {
            throw new BusinessConflictException(PENDING_FLOW_MESSAGE, concurrentFlow);
        }
        return new StartResult(state, expiresAt);
    }

    /**
     * Requires a well-formed, pending and unexpired state without consuming it.
     * @param state plain state from the callback
     */
    @Transactional(readOnly = true)
    public void requirePending(String state) {
        String stateHash = stateHash(state);
        assertUsable(find(stateHash), now());
    }

    /**
     * Tells whether this service generated the state. It only reports ownership:
     * it neither consumes nor validates expiry, so a foreign state can be
     * dispatched elsewhere without being rejected as invalid.
     * @param state plain state from the callback
     * @return true when a flow of this service stores the state hash
     */
    @Transactional(readOnly = true)
    public boolean belongsToThisService(String state) {
        if (state == null || !stateCodec.isWellFormed(state)) {
            return false;
        }
        return flowRepository.findByStateHash(stateCodec.hash(state)).isPresent();
    }

    /**
     * Binds the installation id to the state before any remote call. A retry
     * with the same id is allowed; a different id is rejected.
     * @param state plain state from the callback
     * @param installationId positive installation id
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void claimVerification(String state, long installationId) {
        requirePositive(installationId);
        String stateHash = stateHash(state);
        assertUsable(find(stateHash), now());
        if (flowRepository.claimVerificationIfPending(stateHash, installationId, now()) == 0) {
            throw invalidState();
        }
    }

    /**
     * Consumes the state atomically and returns the administrator that started it.
     * @param state plain state from the callback
     * @param installationId verified installation id
     * @return the actor recorded in the flow
     */
    @Transactional
    public Completion complete(String state, long installationId) {
        requirePositive(installationId);
        String stateHash = stateHash(state);
        Instant now = now();
        GitInstallationFlow flow = find(stateHash);
        assertUsable(flow, now);
        assertSameInstallation(flow, installationId);
        if (flowRepository.consume(stateHash, installationId, now) == 0) {
            throw invalidState();
        }
        return new Completion(flow.getRequestedBy());
    }

    /**
     * Cancels a flow without an installation id, e.g. when the user cancels in GitHub.
     * @param state plain state from the callback
     */
    @Transactional
    public void cancelForCallback(String state) {
        String stateHash = stateHash(state);
        if (flowRepository.cancel(stateHash, now()) == 0) {
            throw invalidState();
        }
    }

    private String stateHash(String state) {
        if (!stateCodec.isWellFormed(state)) {
            throw invalidState();
        }
        return stateCodec.hash(state);
    }

    private GitInstallationFlow find(String stateHash) {
        return flowRepository.findByStateHash(stateHash).orElseThrow(this::invalidState);
    }

    private void assertUsable(GitInstallationFlow flow, Instant now) {
        if (flow.getConsumedAt() != null || !flow.getExpiresAt().isAfter(now)) {
            throw invalidState();
        }
    }

    private void assertSameInstallation(GitInstallationFlow flow, long installationId) {
        Long bound = flow.getVerificationInstallationId();
        if (bound == null || bound != installationId) {
            throw invalidState();
        }
    }

    private void requirePositive(long installationId) {
        if (installationId <= 0) {
            throw new IllegalArgumentException("installation_id must be a positive number");
        }
    }

    private BusinessConflictException invalidState() {
        return new BusinessConflictException(INVALID_STATE_MESSAGE);
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    /**
     * Plain state and expiration of a new flow.
     * @param state single-use plain state
     * @param expiresAt instant after which the state is rejected
     */
    public record StartResult(String state, Instant expiresAt) {
    }

    /**
     * Administrator recorded in the consumed flow.
     * @param requestedBy administrator that started the flow
     */
    public record Completion(String requestedBy) {
    }
}
