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
        when(flowRepository.existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(
                GitIntegrationScope.GLOBAL_REPOSITORY, NOW)).thenReturn(false);
        when(stateCodec.generate()).thenReturn(STATE);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);

        StartInstallationResponseDto response = service.startInstallation(
                new StartInstallationRequestDto("challenge-templates-dev"), ADMIN);

        ArgumentCaptor<GitInstallationFlow> captor = ArgumentCaptor.forClass(GitInstallationFlow.class);
        verify(flowRepository).save(captor.capture());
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
        when(flowRepository.existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(
                GitIntegrationScope.GLOBAL_REPOSITORY, NOW)).thenReturn(true);

        assertThrows(BusinessConflictException.class, () -> service.startInstallation(
                new StartInstallationRequestDto("challenge-templates-dev"), ADMIN));

        verify(flowRepository, never()).save(any());
        verifyNoInteractions(stateCodec);
    }

    @Test
    @DisplayName("startInstallation answers 503 when the GitHub App slug is not configured")
    void startInstallation_noSlug_throwsServiceUnavailable() {
        properties.setAppSlug(" ");

        BackofficeException thrown = assertThrows(BackofficeException.class, () -> service.startInstallation(
                new StartInstallationRequestDto("challenge-templates-dev"), ADMIN));

        assertEquals(503, thrown.getStatusCode().value());
        verify(flowRepository, never()).save(any());
    }

    @Test
    @DisplayName("completeInstallation creates an ACTIVE enabled integration the first time")
    void completeInstallation_firstInstall_createsActiveIntegration() {
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow()));
        when(flowRepository.consume(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(1);
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE);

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
        GitIntegration existing = integration(false, GitIntegrationStatus.ACTIVE);
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow()));
        when(flowRepository.consume(STATE_HASH, 99L, NOW)).thenReturn(1);
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(existing));

        service.completeInstallation("99", STATE);

        verify(integrationRepository).save(existing);
        assertEquals(99L, existing.getInstallationId());
        assertFalse(existing.isEnabled(), "A new installation does not silently re-enable the integration");
        assertEquals(NOW, existing.getUpdatedAt());
    }

    @Test
    @DisplayName("completeInstallation with an unknown state changes nothing")
    void completeInstallation_unknownState_throwsConflictWithoutChanges() {
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.empty());

        assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        verify(flowRepository, never()).consume(any(), anyLong(), any());
        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("completeInstallation with an expired or already used state changes nothing")
    void completeInstallation_expiredOrReplayedState_throwsConflictWithoutChanges() {
        when(stateCodec.hash(STATE)).thenReturn(STATE_HASH);
        when(flowRepository.findByStateHash(STATE_HASH)).thenReturn(Optional.of(pendingFlow()));
        when(flowRepository.consume(STATE_HASH, INSTALLATION_ID, NOW)).thenReturn(0);

        assertThrows(BusinessConflictException.class,
                () -> service.completeInstallation(String.valueOf(INSTALLATION_ID), STATE));

        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("completeInstallation rejects a non-numeric installation id before touching the state")
    void completeInstallation_nonNumericInstallationId_throwsBadRequest() {
        BackofficeException thrown = assertThrows(BackofficeException.class,
                () -> service.completeInstallation("abc", STATE));

        assertEquals(400, thrown.getStatusCode().value());
        verifyNoInteractions(flowRepository, integrationRepository, stateCodec);
    }

    @Test
    @DisplayName("completeInstallation rejects a zero installation id")
    void completeInstallation_zeroInstallationId_throwsBadRequest() {
        BackofficeException thrown = assertThrows(BackofficeException.class,
                () -> service.completeInstallation("0", STATE));

        assertEquals(400, thrown.getStatusCode().value());
    }

    @Test
    @DisplayName("find answers 404 when the integration was never configured")
    void find_notConfigured_throwsNotFound() {
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.find());
    }

    @Test
    @DisplayName("find maps the integration without any secret")
    void find_configured_returnsAdministrativeView() {
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.ACTIVE)));

        GitIntegrationResponseDto response = service.find();

        assertEquals("GITHUB", response.getProvider());
        assertEquals("challenge-templates-dev", response.getOrganization());
        assertEquals(INSTALLATION_ID, response.getInstallationId());
        assertTrue(response.isEnabled());
        assertEquals("ACTIVE", response.getStatus());
    }

    @Test
    @DisplayName("updateEnabled disables the integration and remembers the Idempotency-Key")
    void updateEnabled_disable_savesAndRemembersKey() {
        GitIntegration current = integration(true, GitIntegrationStatus.ACTIVE);
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(current));
        when(integrationRepository.saveAndFlush(current)).thenReturn(current);

        GitIntegrationResponseDto response = service.updateEnabled(false, KEY, ADMIN);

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
        when(stateCodec.hash("enabled=true")).thenReturn(HASH_ENABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.ACTIVE)));

        GitIntegrationResponseDto response = service.updateEnabled(true, KEY, ADMIN);

        assertTrue(response.isEnabled());
        verify(integrationRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("updateEnabled refuses to enable an integration that is not ACTIVE")
    void updateEnabled_enableNonActive_throwsConflict() {
        when(stateCodec.hash("enabled=true")).thenReturn(HASH_ENABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(false, GitIntegrationStatus.DISABLED)));

        assertThrows(BusinessConflictException.class, () -> service.updateEnabled(true, KEY, ADMIN));

        verify(idempotencyRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateEnabled answers 404 when there is no integration")
    void updateEnabled_notConfigured_throwsNotFound() {
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.empty());
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.updateEnabled(false, KEY, ADMIN));
    }

    @Test
    @DisplayName("updateEnabled replays the same key and body with the current state, without writing")
    void updateEnabled_sameKeySameBody_returnsCurrentStateWithoutWriting() {
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.of(GitIntegrationIdempotency.builder()
                .id(KEY).requestHash(HASH_DISABLE).createdAt(NOW.minusSeconds(60)).build()));
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(false, GitIntegrationStatus.ACTIVE)));

        GitIntegrationResponseDto response = service.updateEnabled(false, KEY, ADMIN);

        assertFalse(response.isEnabled());
        verify(integrationRepository, never()).saveAndFlush(any());
        verify(idempotencyRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateEnabled answers 409 when the key comes back with a different body")
    void updateEnabled_sameKeyDifferentBody_throwsConflict() {
        when(stateCodec.hash("enabled=true")).thenReturn(HASH_ENABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.of(GitIntegrationIdempotency.builder()
                .id(KEY).requestHash(HASH_DISABLE).createdAt(NOW.minusSeconds(60)).build()));

        assertThrows(BusinessConflictException.class, () -> service.updateEnabled(true, KEY, ADMIN));

        verifyNoInteractions(integrationRepository);
    }

    @Test
    @DisplayName("updateEnabled treats an expired key as a new request")
    void updateEnabled_expiredKey_processesAsNew() {
        GitIntegration current = integration(true, GitIntegrationStatus.ACTIVE);
        when(stateCodec.hash("enabled=false")).thenReturn(HASH_DISABLE);
        when(idempotencyRepository.findById(KEY)).thenReturn(Optional.of(GitIntegrationIdempotency.builder()
                .id(KEY).requestHash("other").createdAt(NOW.minus(Duration.ofHours(25))).build()));
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(current));
        when(integrationRepository.saveAndFlush(current)).thenReturn(current);

        GitIntegrationResponseDto response = service.updateEnabled(false, KEY, ADMIN);

        assertFalse(response.isEnabled());
    }

    @Test
    @DisplayName("updateEnabled rejects a blank or oversized Idempotency-Key")
    void updateEnabled_invalidKey_throwsIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () -> service.updateEnabled(false, " ", ADMIN));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateEnabled(false, "k".repeat(GitIntegrationIdempotency.ID_MAX_LENGTH + 1), ADMIN));
    }

    @Test
    @DisplayName("resolve returns only the four technical fields when ACTIVE and enabled")
    void resolve_activeAndEnabled_returnsTechnicalView() {
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.ACTIVE)));

        ResolvedGitIntegrationDto resolved = service.resolve();

        assertEquals("GITHUB", resolved.getProvider());
        assertEquals("challenge-templates-dev", resolved.getOrganization());
        assertEquals("https://api.github.com", resolved.getApiBaseUrl());
        assertEquals(INSTALLATION_ID, resolved.getInstallationId());
    }

    @Test
    @DisplayName("resolve answers 404 when there is no integration")
    void resolve_notConfigured_throwsNotFound() {
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.resolve());
    }

    @Test
    @DisplayName("resolve answers 409 when the integration is disabled or not ACTIVE")
    void resolve_notOperable_throwsConflict() {
        when(integrationRepository.findByScope(GitIntegrationScope.GLOBAL_REPOSITORY))
                .thenReturn(Optional.of(integration(false, GitIntegrationStatus.ACTIVE)))
                .thenReturn(Optional.of(integration(true, GitIntegrationStatus.DISABLED)));

        assertThrows(BusinessConflictException.class, () -> service.resolve());
        assertThrows(BusinessConflictException.class, () -> service.resolve());
    }
}
