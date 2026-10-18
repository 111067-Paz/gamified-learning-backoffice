package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegration;
import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence of the Git integrations.
 */
public interface GitIntegrationRepository extends JpaRepository<GitIntegration, UUID> {

    /**
     * Finds the integration of a scope.
     * @param scope scope to look up
     * @return the integration, if it was ever configured
     */
    Optional<GitIntegration> findByScope(GitIntegrationScope scope);
}
