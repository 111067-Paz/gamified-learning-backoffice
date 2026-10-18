package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GitInstallationFlow;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationScope;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence of the temporary installation flows.
 */
public interface GitInstallationFlowRepository extends JpaRepository<GitInstallationFlow, UUID> {

    /**
     * Finds a flow by the hash of its state.
     * @param stateHash SHA-256 hex of the state
     * @return the flow, if any
     */
    Optional<GitInstallationFlow> findByStateHash(String stateHash);

    /**
     * Tells whether a scope has a flow that is neither consumed nor expired.
     * @param scope scope to check
     * @param now reference instant
     * @return true when a pending flow exists
     */
    boolean existsByIntegrationScopeAndConsumedAtIsNullAndExpiresAtAfter(GitIntegrationScope scope, Instant now);

    /**
     * Consumes a flow atomically: the update only matches a pending, unexpired
     * flow, so a replay or a concurrent callback gets zero rows.
     * @param stateHash SHA-256 hex of the state
     * @param installationId installation id received from GitHub
     * @param now reference instant
     * @return 1 when this call consumed the flow, 0 otherwise
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update GitInstallationFlow f set f.consumedAt = :now, f.installationId = :installationId "
            + "where f.stateHash = :stateHash and f.consumedAt is null and f.expiresAt > :now")
    int consume(@Param("stateHash") String stateHash,
                @Param("installationId") Long installationId,
                @Param("now") Instant now);
}
