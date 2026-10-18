package ar.edu.utn.frc.tup.p4.administration.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Idempotency-Key of the Git integration PUT. Unlike the parameters key, it keeps
 * the hash of the request so a retry with a different body can be rejected.
 */
@Entity
@Table(name = "git_integration_idempotency", schema = "administration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GitIntegrationIdempotency {

    /** Maximum length of the Idempotency-Key header. */
    public static final int ID_MAX_LENGTH = 200;

    /** Length of a SHA-256 value in hex. */
    private static final int HASH_LENGTH = 64;

    /** Value of the Idempotency-Key header. */
    @Id
    @Column(name = "id", nullable = false, updatable = false, length = ID_MAX_LENGTH)
    private String id;

    /** SHA-256 hex of the request the key was first used with. */
    @Column(name = "request_hash", nullable = false, length = HASH_LENGTH)
    private String requestHash;

    /** Instant the key was first used. */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
