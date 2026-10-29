package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.GitIntegrationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.ResolvedGitIntegrationDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.VerifiedGitInstallationDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegration;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationIdempotency;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationScope;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationStatus;
import ar.edu.utn.frc.tup.p4.administration.entities.GitProvider;
import ar.edu.utn.frc.tup.p4.administration.exceptions.GitInstallationVerificationException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GitIntegrationMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GitIntegrationIdempotencyRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GitIntegrationRepository;
import ar.edu.utn.frc.tup.p4.administration.services.GitInstallationVerifier;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the global Git integration rules (issue #199).
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for GitIntegrationServiceImpl")
class GitIntegrationServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-10-17T15:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plus(Duration.ofMinutes(15));
    private static final String STATE = "state-value";
    private static final long INSTALLATION_ID = 12345678L;
    private static final String ADMIN = "admin-1";
    private static final String KEY = "6f1c5d2e-0000-4000-8000-000000000001";
    private static final String HASH_DISABLE = "hash-disable";
    private static final String HASH_ENABLE = "hash-enable";

    @Mock
    private GitInstallationFlowService flowService;

    @Mock
    private GitIntegrationRepository integrationRepository;

    @Mock
    private GitIntegrationIdempotencyRepository idempotencyRepository;

    @Mock
    private InstallationStateCodec stateCodec;

    @Mock
    private GitInstallationVerifier verifier;

    @Mock
    private PlatformTransactionManager transactionManager;

    private GitIntegrationProperties properties;

    private GitIntegrationServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new GitIntegrationProperties();
        properties.setAppSlug("tpi-templates");
        properties.setStateTtl(Duration.ofMinutes(15));
        service = new GitIntegrationServiceImpl(flowService, integrationRepository, idempotencyRepository,
                stateCodec, new GitIntegrationMapper(new ModelMapper()), verifier, properties,
                transactionManager, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private GitIntegration integration(boolean enabled, GitIntegrationStatus status) {
        return GitIntegration.builder()
                .scope(GitIntegrationScope.GLOBAL_REPOSITORY)
                .provider(GitProvider.GITHUB)
                .organization("challenge-templates-dev")
                .apiBaseUrl("https://api.github.com")
                .installationId(INSTALLATION_ID)
                .enabled(enabled)
                .status(status)
                .createdAt(NOW.minusSeconds(60))
                .updatedAt(NOW.minusSeconds(60))
                .version(0L)
                .build();
    }

    private VerifiedGitInstallationDto verified(long installationId) {
        return new VerifiedGitInstallationDto(installationId, "challenge-templates-dev", "Organization");
    }

    private void givenTransaction() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @Test
    @DisplayName("startInstallation stores only the state hash and returns the URL with the plain state")
    void startInstallation_valid_storesHashAndReturnsUrl() {
        // GIVEN
        when(flowService.start(ADMIN)).thenReturn(new GitInstallationFlowService.StartResult(STATE, EXPIRES_AT));

        // WHEN
        StartInstallationResponseDto response = service.startInstallation(ADMIN);

        // THEN
        verify(flowService).start(ADMIN);
        assertEquals("https://github.com/apps/tpi-templates/installations/new?state=" + STATE,
                response.getAuthorizationUrl());
        assertEquals(EXPIRES_AT, response.getExpiresAt());
    }

    @Test
    @DisplayName("startInstallation answers 409 while another installation is pending")
    void startInstallation_pending_throwsConflict() {
        // GIVEN
        when(flowService.start(ADMIN)).thenThrow(new BusinessConflictException(
                GitInstallationFlowService.PENDING_FLOW_MESSAGE));

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.startInstallation(ADMIN));

        assertEquals(GitInstallationFlowService.PENDING_FLOW_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("startInstallation answers 503 when the GitHub App slug is not configured")
    void startInstallation_noSlug_throwsServiceUnavailable() {
        // GIVEN
        properties.setAppSlug(" ");

        // WHEN / THEN
        BackofficeException thrown = assertThrows(BackofficeException.class,
                () -> service.startInstallation(ADMIN));

        assertEquals(503, thrown.getStatusCode().value());
        assertEquals("The GitHub App is not configured for this environment", thrown.getReason());
        verifyNoInteractions(flowService);
    }

    @Test
    @DisplayName("completeInstallation verifies, consumes and creates an ACTIVE enabled integration")
    void completeInstallation_firstInstall_createsActiveIntegration() {
        // GIVEN
        givenTransaction();
        when(verifier.verify(INSTALLATION_ID)).thenReturn(verified(INSTALLATION_ID));
        when(flowService.complete(STATE, INSTALLATION_ID))
                .thenReturn(new GitInstallationFlowService.Completion(ADMIN));
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        // WHEN
        service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE);

        // THEN
        verify(flowService).requirePending(STATE);
        verify(flowService).claimVerification(STATE, INSTALLATION_ID);
        verify(verifier).verify(INSTALLATION_ID);
        verify(flowService).complete(STATE, INSTALLATION_ID);
        ArgumentCaptor<GitIntegration> captor = ArgumentCaptor.forClass(GitIntegration.class);
        verify(integrationRepository).save(captor.capture());
        GitIntegration saved = captor.getValue();
        assertEquals(GitIntegrationScope.GLOBAL_REPOSITORY, saved.getScope());
        assertEquals(GitProvider.GITHUB, saved.getProvider());
        assertEquals("challenge-templates-dev", saved.getOrganization());
        assertEquals("https://api.github.com", saved.getApiBaseUrl());
        assertEquals(INSTALLATION_ID, saved.getInstallationId());
        assertEquals(GitIntegrationStatus.ACTIVE, saved.getStatus());
        assertTrue(saved.isEnabled());
        assertEquals(ADMIN, saved.getCreatedBy());
        assertEquals(ADMIN, saved.getUpdatedBy());
    }

    @Test
    @DisplayName("completeInstallation replaces the link and keeps the switch of an existing integration")
    void completeInstallation_existingIntegration_updatesLinkKeepsSwitch() {
        // GIVEN
        givenTransaction();
        GitIntegration existing = integration(false, GitIntegrationStatus.ACTIVE);
        when(verifier.verify(99L)).thenReturn(verified(99L));
        when(flowService.complete(STATE, 99L)).thenReturn(new GitInstallationFlowService.Completion(ADMIN));
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(existing));

        // WHEN
        service.completeInstallation("99", STATE);

        // THEN
        verify(integrationRepository).save(existing);
        assertEquals(99L, existing.getInstallationId());
        assertFalse(existing.isEnabled(), "A new installation does not silently re-enable the integration");
        assertEquals(GitIntegrationStatus.ACTIVE, existing.getStatus());
        assertEquals(NOW, existing.getUpdatedAt());
    }

    @Test
    @DisplayName("completeInstallation rejects a non-numeric id, cancels the flow and never verifies")
    void completeInstallation_nonNumericInstallationId_cancelsAndThrowsBadRequest() {
        // WHEN / THEN
        GitInstallationVerificationException thrown = assertThrows(GitInstallationVerificationException.class,
                () -> service.completeInstallation("abc", STATE));

        assertEquals(HttpStatus.BAD_REQUEST, thrown.getStatus());
        assertEquals("installation_id_invalid", thrown.getCode());
        assertFalse(thrown.isRetryable());
        InOrder order = inOrder(flowService);
        order.verify(flowService).requirePending(STATE);
        order.verify(flowService).cancelForCallback(STATE);
        verify(flowService, never()).claimVerification(any(), anyLong());
        verifyNoInteractions(verifier, transactionManager);
    }

    @Test
    @DisplayName("An invalid state wins over a malformed id without cancelling or calling the verifier")
    void completeInstallation_invalidStateAndMalformedId_throwsConflictWithoutCancellation() {
        // GIVEN
        doThrow(new BusinessConflictException(GitInstallationFlowService.INVALID_STATE_MESSAGE))
                .when(flowService).requirePending(STATE);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation("abc", STATE));

        assertEquals(GitInstallationFlowService.INVALID_STATE_MESSAGE, thrown.getReason());
        verify(flowService).requirePending(STATE);
        verify(flowService, never()).cancelForCallback(any());
        verify(flowService, never()).claimVerification(any(), anyLong());
        verifyNoInteractions(verifier, integrationRepository, transactionManager);
    }

    @Test
    @DisplayName("completeInstallation rejects a zero id and cancels the flow")
    void completeInstallation_zeroInstallationId_cancelsAndThrowsBadRequest() {
        // WHEN / THEN
        GitInstallationVerificationException thrown = assertThrows(GitInstallationVerificationException.class,
                () -> service.completeInstallation("0", STATE));

        assertEquals(HttpStatus.BAD_REQUEST, thrown.getStatus());
        verify(flowService).cancelForCallback(STATE);
        verifyNoInteractions(verifier);
    }

    @Test
    @DisplayName("completeInstallation with an unknown state changes nothing")
    void completeInstallation_unknownState_throwsConflictWithoutChanges() {
        // GIVEN
        doThrow(new BusinessConflictException(GitInstallationFlowService.INVALID_STATE_MESSAGE))
                .when(flowService).requirePending(STATE);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        assertEquals(GitInstallationFlowService.INVALID_STATE_MESSAGE, thrown.getReason());
        verifyNoInteractions(verifier, transactionManager);
    }

    @Test
    @DisplayName("completeInstallation rejects a different id before the remote call")
    void completeInstallation_differentBoundId_neverVerifies() {
        // GIVEN
        doThrow(new BusinessConflictException(GitInstallationFlowService.INVALID_STATE_MESSAGE))
                .when(flowService).claimVerification(STATE, INSTALLATION_ID);

        // WHEN / THEN
        assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));
        verifyNoInteractions(verifier, transactionManager);
    }

    @Test
    @DisplayName("A terminal verification failure cancels the flow and never persists")
    void completeInstallation_terminalVerificationFailure_cancelsFlow() {
        // GIVEN
        when(verifier.verify(INSTALLATION_ID)).thenThrow(new GitInstallationVerificationException(
                HttpStatus.UNPROCESSABLE_ENTITY, "installation_not_found_for_app",
                "No installation of this GitHub App was found for that id.", false));

        // WHEN / THEN
        GitInstallationVerificationException thrown = assertThrows(GitInstallationVerificationException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        assertFalse(thrown.isRetryable());
        verify(flowService).cancelForCallback(STATE);
        verify(flowService, never()).complete(any(), anyLong());
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("A cancellation data-access failure preserves the original terminal error and the claim")
    void completeInstallation_terminalFailureCancellationDataAccess_failsWithOriginalError() {
        // GIVEN
        GitInstallationVerificationException original = new GitInstallationVerificationException(
                HttpStatus.UNPROCESSABLE_ENTITY, "installation_not_found_for_app",
                "No installation of this GitHub App was found for that id.", false);
        when(verifier.verify(INSTALLATION_ID)).thenThrow(original);
        doThrow(new DataAccessResourceFailureException("cleanup failed"))
                .when(flowService).cancelForCallback(STATE);

        // WHEN
        GitInstallationVerificationException thrown = assertThrows(GitInstallationVerificationException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        // THEN
        assertSame(original, thrown);
        assertEquals("installation_not_found_for_app", thrown.getCode());
        verify(flowService, times(1)).claimVerification(STATE, INSTALLATION_ID);
        verify(flowService, never()).complete(any(), anyLong());
        verifyNoInteractions(integrationRepository, transactionManager);
    }

    @Test
    @DisplayName("A cancellation commit failure preserves the original terminal error and the claim")
    void completeInstallation_terminalFailureCancellationCommit_failsWithOriginalError() {
        // GIVEN
        GitInstallationVerificationException original = new GitInstallationVerificationException(
                HttpStatus.UNPROCESSABLE_ENTITY, "installation_not_found_for_app",
                "No installation of this GitHub App was found for that id.", false);
        when(verifier.verify(INSTALLATION_ID)).thenThrow(original);
        doThrow(new TransactionSystemException("commit failed"))
                .when(flowService).cancelForCallback(STATE);

        // WHEN
        GitInstallationVerificationException thrown = assertThrows(GitInstallationVerificationException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        // THEN
        assertSame(original, thrown);
        assertEquals("installation_not_found_for_app", thrown.getCode());
        verify(flowService, times(1)).claimVerification(STATE, INSTALLATION_ID);
        verify(flowService, never()).complete(any(), anyLong());
        verifyNoInteractions(integrationRepository, transactionManager);
    }

    @Test
    @DisplayName("A retryable verification failure leaves the flow pending for a retry")
    void completeInstallation_retryableVerificationFailure_keepsFlow() {
        // GIVEN
        when(verifier.verify(INSTALLATION_ID)).thenThrow(new GitInstallationVerificationException(
                HttpStatus.SERVICE_UNAVAILABLE, "github_unavailable",
                "The installation verification service is unavailable right now.", true, "30"));

        // WHEN / THEN
        GitInstallationVerificationException thrown = assertThrows(GitInstallationVerificationException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        assertTrue(thrown.isRetryable());
        assertEquals("30", thrown.getRetryAfter());
        verify(flowService, never()).cancelForCallback(any());
        verify(flowService, never()).complete(any(), anyLong());
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("An inconsistent verified response is retryable and does not cancel the flow")
    void completeInstallation_inconsistentResponse_doesNotPersist() {
        // GIVEN
        when(verifier.verify(INSTALLATION_ID)).thenReturn(verified(99L));

        // WHEN / THEN
        GitInstallationVerificationException thrown = assertThrows(GitInstallationVerificationException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        assertEquals("github_installation_response_invalid", thrown.getCode());
        assertTrue(thrown.isRetryable());
        verify(flowService, never()).cancelForCallback(any());
        verify(flowService, never()).complete(any(), anyLong());
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("A persistence failure rolls back the consume and leaves the flow pending")
    void completeInstallation_persistenceFailure_rollsBack() {
        // GIVEN
        givenTransaction();
        when(verifier.verify(INSTALLATION_ID)).thenReturn(verified(INSTALLATION_ID));
        when(flowService.complete(STATE, INSTALLATION_ID))
                .thenReturn(new GitInstallationFlowService.Completion(ADMIN));
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());
        when(integrationRepository.save(any())).thenThrow(new DataIntegrityViolationException("boom"));

        // WHEN / THEN
        assertThrows(DataIntegrityViolationException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));
        verify(transactionManager).rollback(any());
    }

    @Test
    @DisplayName("find answers 404 when the integration was never configured")
    void find_notConfigured_throwsNotFound() {
        // GIVEN
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        // WHEN / THEN
        ResourceNotFoundException thrown = assertThrows(ResourceNotFoundException.class, () -> service.find());

        assertEquals("The global Git integration is not configured", thrown.getReason());
    }

    @Test
    @DisplayName("find maps the integration without any secret")
    void find_configured_returnsAdministrativeView() {
        // GIVEN
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.ACTIVE)));

        // WHEN
        GitIntegrationResponseDto response = service.find();

        // THEN
        assertEquals("GITHUB", response.getProvider());
        assertEquals("challenge-templates-dev", response.getOrganization());
        assertEquals("https://api.github.com", response.getApiBaseUrl());
        assertEquals(INSTALLATION_ID, response.getInstallationId());
        assertTrue(response.isEnabled());
        assertEquals("ACTIVE", response.getStatus());
        assertEquals(NOW.minusSeconds(60), response.getUpdatedAt());
    }

    @Test
    @DisplayName("resolve maps the technical view only when ACTIVE and enabled")
    void resolve_activeAndEnabled_returnsTechnicalView() {
        // GIVEN
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.ACTIVE)));

        // WHEN
        ResolvedGitIntegrationDto response = service.resolve();

        // THEN
        assertEquals("GITHUB", response.getProvider());
        assertEquals("challenge-templates-dev", response.getOrganization());
        assertEquals("https://api.github.com", response.getApiBaseUrl());
        assertEquals(INSTALLATION_ID, response.getInstallationId());
    }

    @Test
    @DisplayName("resolve answers 409 when the integration is disabled")
    void resolve_disabled_throwsConflict() {
        // GIVEN
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(false, GitIntegrationStatus.ACTIVE)));

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class, () -> service.resolve());

        assertEquals("The global Git integration is not ready to operate", thrown.getReason());
    }

    @Test
    @DisplayName("updateEnabled disables the integration and remembers the Idempotency-Key")
    void updateEnabled_disable_savesAndRemembersKey() {
        // GIVEN
        GitIntegration current = integration(true, GitIntegrationStatus.ACTIVE);
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(current));
        when(integrationRepository.saveAndFlush(current)).thenReturn(current);

        // WHEN
        GitIntegrationResponseDto response = service.updateEnabled(false, KEY, ADMIN);

        // THEN
        assertFalse(response.isEnabled());
        assertEquals(ADMIN, current.getUpdatedBy());
        ArgumentCaptor<GitIntegrationIdempotency> captor = ArgumentCaptor.forClass(GitIntegrationIdempotency.class);
        verify(idempotencyRepository).save(captor.capture());
        assertEquals(KEY, captor.getValue().getId());
        assertEquals(HASH_DISABLE, captor.getValue().getRequestHash());
    }

    @Test
    @DisplayName("updateEnabled with the value it already has does not write the integration")
    void updateEnabled_sameValue_doesNotSaveIntegration() {
        // GIVEN
        when(stateCodec.hash("enabled=true")).thenReturn(HASH_ENABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.ACTIVE)));

        // WHEN
        GitIntegrationResponseDto response = service.updateEnabled(true, KEY, ADMIN);

        // THEN
        assertTrue(response.isEnabled());
        verify(integrationRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("updateEnabled refuses to enable an integration that is not ACTIVE")
    void updateEnabled_enableNonActive_throwsConflict() {
        // GIVEN
        when(stateCodec.hash("enabled=true")).thenReturn(HASH_ENABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(false, GitIntegrationStatus.DISABLED)));

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.updateEnabled(true, KEY, ADMIN));

        assertEquals("The integration is not ACTIVE, so it cannot be enabled", thrown.getReason());
        verify(idempotencyRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateEnabled replays the same key and body with the current state, without writing")
    void updateEnabled_sameKeySameBody_returnsCurrentStateWithoutWriting() {
        // GIVEN
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.of(GitIntegrationIdempotency.builder()
                .id(KEY).requestHash(HASH_DISABLE).createdAt(NOW.minusSeconds(60)).build()));
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(false, GitIntegrationStatus.ACTIVE)));

        // WHEN
        GitIntegrationResponseDto response = service.updateEnabled(false, KEY, ADMIN);

        // THEN
        assertFalse(response.isEnabled());
        verify(integrationRepository, never()).saveAndFlush(any());
        verify(idempotencyRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateEnabled answers 409 when the key comes back with a different body")
    void updateEnabled_sameKeyDifferentBody_throwsConflict() {
        // GIVEN
        when(stateCodec.hash("enabled=true")).thenReturn(HASH_ENABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.of(GitIntegrationIdempotency.builder()
                .id(KEY).requestHash(HASH_DISABLE).createdAt(NOW.minusSeconds(60)).build()));

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.updateEnabled(true, KEY, ADMIN));

        assertEquals("The Idempotency-Key was already used with a different request", thrown.getReason());
    }
}
