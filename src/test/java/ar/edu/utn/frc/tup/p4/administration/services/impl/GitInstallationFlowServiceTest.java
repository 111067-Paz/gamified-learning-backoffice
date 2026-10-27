package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.GitInstallationFlow;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationScope;
import ar.edu.utn.frc.tup.p4.administration.repositories.GitInstallationFlowRepository;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the transactional state lifecycle.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for GitInstallationFlowService")
class GitInstallationFlowServiceTest {

    private static final Instant NOW = Instant.parse("2026-10-24T15:00:00Z");
    private static final String STATE = "state-value";
    private static final String STATE_HASH = "hash-of-state";
    private static final String ADMIN = "admin-1";
    private static final long INSTALLATION_ID = 12345678L;

    @Mock
    private GitInstallationFlowRepository flowRepository;

    @Mock
    private InstallationStateCodec stateCodec;

    private GitInstallationFlowService service;

    @BeforeEach
    void setUp() {
        GitIntegrationProperties properties = new GitIntegrationProperties();
        properties.setStateTtl(Duration.ofMinutes(15));
        service = new GitInstallationFlowService(flowRepository, stateCodec, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private GitInstallationFlow pendingFlow(Long verificationId) {
        return GitInstallationFlow.builder()
                .integrationScope(GitIntegrationScope.GLOBAL_REPOSITORY)
                .stateHash(STATE_HASH)
                .requestedBy(ADMIN)
                .expiresAt(NOW.plusSeconds(60))
                .verificationInstallationId(verificationId)
                .build();
    }

    @Test
    @DisplayName("start stores only the hash, without a manual organization")
    void start_valid_storesHashWithoutOrganization() {
        // GIVEN
        when(stateCodec.generate()).thenReturn(STATE);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);

        // WHEN
        GitInstallationFlowService.StartResult result = service.start(ADMIN);

        // THEN
        ArgumentCaptor<GitInstallationFlow> captor = ArgumentCaptor.forClass(GitInstallationFlow.class);
        verify(flowRepository).expirePendingFlows(GitIntegrationScope.GLOBAL_REPOSITORY, NOW);
        verify(flowRepository).saveAndFlush(captor.capture());
        GitInstallationFlow saved = captor.getValue();
        assertEquals(STATE_HASH, saved.getStateHash());
        assertNull(saved.getRequestedOrganization());
        assertNull(saved.getVerificationInstallationId());
        assertEquals(ADMIN, saved.getRequestedBy());
        assertEquals(NOW.plus(Duration.ofMinutes(15)), saved.getExpiresAt());
        assertEquals(STATE, result.state());
        assertEquals(saved.getExpiresAt(), result.expiresAt());
    }

    @Test
    @DisplayName("start answers 409 while another flow is pending")
    void start_pending_throwsConflict() {
        // GIVEN
        when(flowRepository.existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(
                GitIntegrationScope.GLOBAL_REPOSITORY, NOW)).thenReturn(true);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.start(ADMIN));

        assertEquals(GitInstallationFlowService.PENDING_FLOW_MESSAGE, thrown.getReason());
        verify(flowRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("start answers 409 when a concurrent transaction wins the partial unique index")
    void start_concurrentInsert_throwsConflict() {
        // GIVEN
        when(stateCodec.generate()).thenReturn(STATE);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.start(ADMIN));

        assertEquals(GitInstallationFlowService.PENDING_FLOW_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("requirePending rejects a malformed state before touching the repository")
    void requirePending_malformedState_throwsConflict() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(false);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.requirePending(STATE));

        assertEquals(GitInstallationFlowService.INVALID_STATE_MESSAGE, thrown.getReason());
        verifyNoInteractions(flowRepository);
    }

    @Test
    @DisplayName("requirePending rejects an unknown state")
    void requirePending_unknownState_throwsConflict() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.empty());

        // WHEN / THEN
        assertThrows(BusinessConflictException.class, () -> service.requirePending(STATE));
    }

    @Test
    @DisplayName("requirePending rejects an expired or consumed state")
    void requirePending_expiredOrConsumed_throwsConflict() {
        // GIVEN
        GitInstallationFlow consumed = pendingFlow(null);
        consumed.setConsumedAt(NOW);
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(consumed));

        // WHEN / THEN
        assertThrows(BusinessConflictException.class, () -> service.requirePending(STATE));
    }

    @Test
    @DisplayName("claimVerification binds a fresh state and allows the same id again")
    void claimVerification_valid_bindsAndAllowsSameId() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow(null)));
        when(flowRepository.claimVerificationIfPending(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(1);

        // WHEN
        service.claimVerification(STATE, INSTALLATION_ID);

        // THEN
        verify(flowRepository).claimVerificationIfPending(STATE_HASH, INSTALLATION_ID, NOW);
    }

    @Test
    @DisplayName("claimVerification rejects a different id atomically")
    void claimVerification_differentId_throwsConflict() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow(99L)));
        when(flowRepository.claimVerificationIfPending(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(0);

        // WHEN / THEN
        assertThrows(BusinessConflictException.class,
                () -> service.claimVerification(STATE, INSTALLATION_ID));
    }

    @Test
    @DisplayName("claimVerification rejects a non-positive id before touching the state")
    void claimVerification_nonPositiveId_throwsIllegalArgument() {
        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> service.claimVerification(STATE, 0L));
        verifyNoInteractions(flowRepository, stateCodec);
    }

    @Test
    @DisplayName("complete consumes a state bound to the same id and returns the actor")
    void complete_valid_consumesAndReturnsActor() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow(INSTALLATION_ID)));
        when(flowRepository.consume(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(1);

        // WHEN
        GitInstallationFlowService.Completion completion = service.complete(STATE, INSTALLATION_ID);

        // THEN
        assertEquals(ADMIN, completion.requestedBy());
        verify(flowRepository).consume(STATE_HASH, INSTALLATION_ID, NOW);
    }

    @Test
    @DisplayName("complete rejects an unbound or differently bound state before consuming")
    void complete_unboundOrDifferentId_throwsConflict() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow(99L)));

        // WHEN / THEN
        assertThrows(BusinessConflictException.class, () -> service.complete(STATE, INSTALLATION_ID));
        verify(flowRepository, never()).consume(any(), any(), any());
    }

    @Test
    @DisplayName("complete answers 409 when a concurrent callback consumed the state")
    void complete_concurrentConsume_throwsConflict() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow(INSTALLATION_ID)));
        when(flowRepository.consume(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(0);

        // WHEN / THEN
        assertThrows(BusinessConflictException.class, () -> service.complete(STATE, INSTALLATION_ID));
    }

    @Test
    @DisplayName("cancelForCallback invalidates the state")
    void cancelForCallback_valid_cancels() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.cancel(STATE_HASH, NOW)).thenReturn(1);

        // WHEN
        service.cancelForCallback(STATE);

        // THEN
        verify(flowRepository).cancel(STATE_HASH, NOW);
    }

    @Test
    @DisplayName("cancelForCallback rejects a malformed state")
    void cancelForCallback_malformed_throwsConflict() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(false);

        // WHEN / THEN
        assertThrows(BusinessConflictException.class, () -> service.cancelForCallback(STATE));
        verifyNoInteractions(flowRepository);
    }

    @Test
    @DisplayName("belongsToThisService returns false for a null state without throwing")
    void belongsToThisService_nullState_returnsFalseWithoutThrowing() {
        // WHEN
        boolean belongs = service.belongsToThisService(null);

        // THEN
        assertFalse(belongs);
        verifyNoInteractions(flowRepository);
    }

    @Test
    @DisplayName("belongsToThisService returns false for a malformed state without throwing")
    void belongsToThisService_malformedState_returnsFalseWithoutThrowing() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(false);

        // WHEN
        boolean belongs = service.belongsToThisService(STATE);

        // THEN
        assertFalse(belongs);
        verifyNoInteractions(flowRepository);
    }

    @Test
    @DisplayName("belongsToThisService returns false when no flow has the state hash")
    void belongsToThisService_missingFlow_returnsFalse() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.empty());

        // WHEN
        boolean belongs = service.belongsToThisService(STATE);

        // THEN
        assertFalse(belongs);
        verify(flowRepository).findByStateHash(STATE_HASH);
    }

    @Test
    @DisplayName("belongsToThisService returns true when a flow has the state hash")
    void belongsToThisService_existingFlow_returnsTrue() {
        // GIVEN
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow(null)));

        // WHEN
        boolean belongs = service.belongsToThisService(STATE);

        // THEN
        assertTrue(belongs);
        verify(flowRepository).findByStateHash(STATE_HASH);
    }

    @Test
    @DisplayName("belongsToThisService keeps a consumed flow unchanged without saving it")
    void belongsToThisService_consumedFlow_returnsTrueAndLeavesItUnchanged() {
        // GIVEN
        GitInstallationFlow consumed = pendingFlow(INSTALLATION_ID);
        consumed.setConsumedAt(NOW.minusSeconds(30));
        consumed.setExpiresAt(NOW.minusSeconds(60));
        when(stateCodec.isWellFormed(STATE)).thenReturn(true);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(consumed));

        // WHEN
        boolean belongs = service.belongsToThisService(STATE);

        // THEN
        assertTrue(belongs);
        assertEquals(NOW.minusSeconds(30), consumed.getConsumedAt());
        assertEquals(INSTALLATION_ID, consumed.getVerificationInstallationId());
        verify(flowRepository).findByStateHash(STATE_HASH);
        verify(flowRepository, never()).save(any());
        verify(flowRepository, never()).consume(any(), any(), any());
        verify(flowRepository, never()).cancel(any(), any());
    }
}
