package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegrationIdempotency;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence of the Idempotency-Keys of the Git integration PUT.
 */
public interface GitIntegrationIdempotencyRepository extends JpaRepository<GitIntegrationIdempotency, String> {
}
