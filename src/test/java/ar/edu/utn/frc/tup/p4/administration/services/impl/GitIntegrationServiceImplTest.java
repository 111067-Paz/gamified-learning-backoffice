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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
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

    /** Fixed instant of the tests. */
    private static final Instant NOW = Instant.parse("2026-10-17T15:00:00Z");

    /** Plain state returned by the mocked codec. */
    private static final String STATE = "plain-state";

    /** Hash returned by the mocked codec for the state. */
    private static final String STATE_HASH = "hash-of-state";

    /** Installation id used by the tests. */
    private static final long INSTALLATION_ID = 12345678L;

    /** Administrator of the tests. */
    private static final String ADMIN = "admin-1";

    /** Idempotency-Key of the tests. */
    private static final String KEY = "6f1c5d2e-0000-4000-8000-000000000001";

    /** Hash the mocked codec returns for enabled=false. */
    private static final String HASH_DISABLE = "hash-disable";

    /** Hash the mocked codec returns for enabled=true. */
    private static final String HASH_ENABLE = "hash-enable";

    /** Installation flows. */
    @Mock
    private GitInstallationFlowRepository flowRepository;

    /** Integrations. */
    @Mock
    private GitIntegrationRepository integrationRepository;

    /** Idempotency keys. */
    @Mock
    private GitIntegrationIdempotencyRepository idempotencyRepository;

    /** State generation and hashing. */
    @Mock
    private InstallationStateCodec stateCodec;

    /** Settings of the tests. */
    private GitIntegrationProperties properties;

    /** Service under test. */
    private GitIntegrationServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new GitIntegrationProperties();
        properties.setAppSlug("tpi-templates");
        properties.setStateTtl(Duration.ofMinutes(15));
        service = new GitIntegrationServiceImpl(flowRepository, integrationRepository, idempotencyRepository,
                stateCodec, properties, Clock.fixed(NOW, ZoneOffset.UTC));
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

    private GitInstallationFlow pendingFlow() {
        return GitInstallationFlow.builder()
                .integrationScope(GitIntegrationScope.GLOBAL_REPOSITORY)
                .requestedOrganization("challenge-templates-dev")
                .stateHash(STATE_HASH)
                .requestedBy(ADMIN)
                .expiresAt(NOW.plusSeconds(60))
                .build();
    }

    @Test
    @DisplayName("startInstallation stores only the state hash and returns the URL with the plain state")
    void startInstallation_validRequest_storesHashAndReturnsUrl() {
        // GIVEN
        when(flowRepository.existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(
                GitIntegrationScope.GLOBAL_REPOSITORY, NOW)).thenReturn(false);
        when(stateCodec.generate()).thenReturn(STATE);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);

        // WHEN
        StartInstallationResponseDto response = service.startInstallation(
                new StartInstallationRequestDto("challenge-templates-dev"), ADMIN);

        // THEN
        ArgumentCaptor<GitInstallationFlow> captor = ArgumentCaptor.forClass(GitInstallationFlow.class);
        verify(flowRepository).expirePendingFlows(GitIntegrationScope.GLOBAL_REPOSITORY, NOW);
        verify(flowRepository).saveAndFlush(captor.capture());
        GitInstallationFlow saved = captor.getValue();
        assertEquals(STATE_HASH, saved.getStateHash(), "Only the hash is persisted");
        assertEquals("challenge-templates-dev", saved.getRequestedOrganization());
        assertEquals(ADMIN, saved.getRequestedBy());
        assertEquals(NOW.plus(Duration.ofMinutes(15)), saved.getExpiresAt());
        assertEquals("https://github.com/apps/tpi-templates/installations/new?state=" + STATE,
                response.getAuthorizationUrl());
        assertEquals(saved.getExpiresAt(), response.getExpiresAt());
    }

    @Test
    @DisplayName("startInstallation answers 409 while another installation is pending")
    void startInstallation_pendingFlow_throwsConflict() {
        // GIVEN
        when(flowRepository.existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(
                GitIntegrationScope.GLOBAL_REPOSITORY, NOW)).thenReturn(true);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.startInstallation(new StartInstallationRequestDto("challenge-templates-dev"), ADMIN));

        assertEquals("There is already a pending installation for the global repository", thrown.getReason());
        verify(flowRepository, never()).saveAndFlush(any());
        verifyNoInteractions(stateCodec);
    }

    @Test
    @DisplayName("startInstallation answers 409 when a concurrent transaction inserts a pending flow")
    void startInstallation_concurrentInsert_throwsConflict() {
        // GIVEN
        when(stateCodec.generate()).thenReturn(STATE);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate pending"));

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.startInstallation(new StartInstallationRequestDto("challenge-templates-dev"), ADMIN));

        assertEquals("There is already a pending installation for the global repository", thrown.getReason());
    }

    @Test
    @DisplayName("startInstallation answers 503 when the GitHub App slug is not configured")
    void startInstallation_noSlug_throwsServiceUnavailable() {
        // GIVEN
        properties.setAppSlug(" ");

        // WHEN / THEN
        BackofficeException thrown = assertThrows(BackofficeException.class, () -> service.startInstallation(
                new StartInstallationRequestDto("challenge-templates-dev"), ADMIN));

        assertEquals(503, thrown.getStatusCode().value());
        assertEquals("The GitHub App is not configured for this environment", thrown.getReason());
        verify(flowRepository, never()).save(any());
    }

    @Test
    @DisplayName("completeInstallation creates an ACTIVE enabled integration the first time")
    void completeInstallation_firstInstall_createsActiveIntegration() {
        // GIVEN
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow()));
        when(flowRepository.consume(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(1);
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        // WHEN
        service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE);

        // THEN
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
    }

    @Test
    @DisplayName("completeInstallation replaces the link and keeps the switch of an existing integration")
    void completeInstallation_existingIntegration_updatesLinkKeepsSwitch() {
        // GIVEN
        GitIntegration existing = integration(false, GitIntegrationStatus.ACTIVE);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow()));
        when(flowRepository.consume(STATE_HASH, 99L, NOW)).thenReturn(1);
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(existing));

        // WHEN
        service.completeInstallation("99", STATE);

        // THEN
        verify(integrationRepository).save(existing);
        assertEquals(99L, existing.getInstallationId());
        assertFalse(existing.isEnabled(), "A new installation does not silently re-enable the integration");
        assertEquals(NOW, existing.getUpdatedAt());
    }

    @Test
    @DisplayName("completeInstallation with an unknown state changes nothing")
    void completeInstallation_unknownState_throwsConflictWithoutChanges() {
        // GIVEN
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.empty());

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        assertEquals("The installation state is invalid, expired or already used", thrown.getReason());
        verify(flowRepository, never()).consume(any(), anyLong(), any());
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("completeInstallation with an expired or already used state changes nothing")
    void completeInstallation_expiredOrReplayedState_throwsConflictWithoutChanges() {
        // GIVEN
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow()));
        when(flowRepository.consume(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(0);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        assertEquals("The installation state is invalid, expired or already used", thrown.getReason());
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("completeInstallation rejects a non-numeric installation id before touching the state")
    void completeInstallation_nonNumericInstallationId_throwsBadRequest() {
        // GIVEN
        String installationId = "abc";

        // WHEN / THEN
        BackofficeException thrown = assertThrows(BackofficeException.class,
                () -> service.completeInstallation(installationId, STATE));

        assertEquals(400, thrown.getStatusCode().value());
        assertEquals("installation_id must be a positive number", thrown.getReason());
        verifyNoInteractions(flowRepository, integrationRepository, stateCodec);
    }

    @Test
    @DisplayName("completeInstallation rejects a zero installation id")
    void completeInstallation_zeroInstallationId_throwsBadRequest() {
        // GIVEN
        String installationId = "0";

        // WHEN / THEN
        BackofficeException thrown = assertThrows(BackofficeException.class,
                () -> service.completeInstallation(installationId, STATE));

        assertEquals(400, thrown.getStatusCode().value());
        assertEquals("installation_id must be a positive number", thrown.getReason());
    }

    @Test
    @DisplayName("cancelInstallation invalidates the state and marks the flow consumed")
    void cancelInstallation_validState_cancelsFlow() {
        // GIVEN
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.cancel(STATE_HASH, NOW)).thenReturn(1);

        // WHEN
        service.cancelInstallation(STATE);

        // THEN
        verify(flowRepository).cancel(STATE_HASH, NOW);
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("cancelInstallation rejects a blank state with conflict")
    void cancelInstallation_blankState_throwsConflict() {
        // GIVEN
        String blankState = " ";

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.cancelInstallation(blankState));

        assertEquals("The installation state is invalid, expired or already used", thrown.getReason());
        verifyNoInteractions(flowRepository, stateCodec, integrationRepository);
    }

    @Test
    @DisplayName("cancelInstallation with an expired or already used state throws conflict")
    void cancelInstallation_expiredOrAlreadyConsumedState_throwsConflict() {
        // GIVEN
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.cancel(STATE_HASH, NOW)).thenReturn(0);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.cancelInstallation(STATE));

        assertEquals("The installation state is invalid, expired or already used", thrown.getReason());
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("cancelInstallation replaying an already cancelled state throws conflict")
    void cancelInstallation_replayedState_throwsConflict() {
        // GIVEN
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.cancel(STATE_HASH, NOW)).thenReturn(0);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.cancelInstallation(STATE));

        assertEquals("The installation state is invalid, expired or already used", thrown.getReason());
        verify(flowRepository).cancel(STATE_HASH, NOW);
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("completeInstallation with a cancelled state throws conflict")
    void completeInstallation_cancelledState_throwsConflict() {
        // GIVEN
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow()));
        when(flowRepository.consume(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(0);

        // WHEN / THEN
        BusinessConflictException thrown = assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        assertEquals("The installation state is invalid, expired or already used", thrown.getReason());
        verifyNoInteractions(integrationRepository);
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
        assertEquals(INSTALLATION_ID, response.getInstallationId());
        assertTrue(response.isEnabled());
        assertEquals("ACTIVE", response.getStatus());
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
    @DisplayName("updateEnabled answers 404 when there is no integration")
    void updateEnabled_notConfigured_throwsNotFound() {
        // GIVEN
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        // WHEN / THEN
        ResourceNotFoundException thrown = assertThrows(ResourceNotFoundException.class,
                () -> service.updateEnabled(false, KEY, ADMIN));

        assertEquals("The global Git integration is not configured", thrown.getReason());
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
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("updateEnabled treats an expired key as a new request")
    void updateEnabled_expiredKey_processesAsNew() {
        // GIVEN
        GitIntegration current = integration(true, GitIntegrationStatus.ACTIVE);
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.of(GitIntegrationIdempotency.builder()
                .id(KEY).requestHash("other").createdAt(NOW.minus(Duration.ofHours(25))).build()));
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(current));
        when(integrationRepository.saveAndFlush(current)).thenReturn(current);

        // WHEN
        GitIntegrationResponseDto response = service.updateEnabled(false, KEY, ADMIN);

        // THEN
        assertFalse(response.isEnabled());
    }

    @Test
    @DisplayName("updateEnabled rejects a blank or oversized Idempotency-Key")
    void updateEnabled_invalidKey_throwsIllegalArgument() {
        // GIVEN
        String oversizedKey = "k".repeat(GitIntegrationIdempotency.ID_MAX_LENGTH + 1);

        // WHEN / THEN
        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> service.updateEnabled(false, " ", ADMIN));
        IllegalArgumentException oversized = assertThrows(IllegalArgumentException.class,
                () -> service.updateEnabled(false, oversizedKey, ADMIN));

        assertEquals("Idempotency-Key is missing or too long", blank.getMessage());
        assertEquals("Idempotency-Key is missing or too long", oversized.getMessage());
    }

    @Test
    @DisplayName("resolve returns only the four technical fields when ACTIVE and enabled")
    void resolve_activeAndEnabled_returnsTechnicalView() {
        // GIVEN
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.ACTIVE)));

        // WHEN
        ResolvedGitIntegrationDto resolved = service.resolve();

        // THEN
        assertEquals("GITHUB", resolved.getProvider());
        assertEquals("challenge-templates-dev", resolved.getOrganization());
        assertEquals("https://api.github.com", resolved.getApiBaseUrl());
        assertEquals(INSTALLATION_ID, resolved.getInstallationId());
    }

    @Test
    @DisplayName("resolve answers 404 when there is no integration")
    void resolve_notConfigured_throwsNotFound() {
        // GIVEN
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        // WHEN / THEN
        ResourceNotFoundException thrown = assertThrows(ResourceNotFoundException.class, () -> service.resolve());

        assertEquals("The global Git integration is not configured", thrown.getReason());
    }

    @Test
    @DisplayName("resolve answers 409 when the integration is disabled or not ACTIVE")
    void resolve_notOperable_throwsConflict() {
        // GIVEN
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(false, GitIntegrationStatus.ACTIVE)))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.DISABLED)));

        // WHEN / THEN
        BusinessConflictException disabled = assertThrows(BusinessConflictException.class, () -> service.resolve());
        BusinessConflictException notActive = assertThrows(BusinessConflictException.class, () -> service.resolve());

        assertEquals("The global Git integration is not ready to operate", disabled.getReason());
        assertEquals("The global Git integration is not ready to operate", notActive.getReason());
    }
}
