package ar.edu.utn.frc.tup.p4.administration.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Temporary installation flow started by an administrator. Only the hash of the
 * {@code state} is stored; the plain value exists once, in the authorization URL.
 */
@Entity
@Table(name = "git_installation_flow", schema = "administration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GitInstallationFlow {

    /** Length of a SHA-256 value in hex. */
    public static final int STATE_HASH_LENGTH = 64;

    /** Maximum length of a code column. */
    private static final int CODE_LENGTH = 30;

    /** Maximum length of an actor identifier. */
    private static final int ACTOR_LENGTH = 100;

    /** Primary key. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Scope the flow belongs to. */
    @Enumerated(EnumType.STRING)
    @Column(name = "integration_scope", nullable = false, updatable = false, length = CODE_LENGTH)
    private GitIntegrationScope integrationScope;

    /** Legacy manually requested organization; null for verified flows. */
    @Column(name = "requested_organization", updatable = false,
            length = GitIntegration.ORGANIZATION_MAX_LENGTH)
    private String requestedOrganization;

    /** Installation id bound to this state before the remote verification. */
    @Column(name = "verification_installation_id")
    private Long verificationInstallationId;

    /** SHA-256 hex of the state. */
    @Column(name = "state_hash", nullable = false, unique = true, updatable = false, length = STATE_HASH_LENGTH)
    private String stateHash;

    /** Administrator that started the flow. */
    @Column(name = "requested_by", updatable = false, length = ACTOR_LENGTH)
    private String requestedBy;

    /** Instant after which the state is no longer valid. */
    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    /** Instant the state was consumed; null while pending. */
    @Column(name = "consumed_at")
    private Instant consumedAt;

    /** Installation id received in the callback; null until then. */
    @Column(name = "installation_id")
    private Long installationId;
}
