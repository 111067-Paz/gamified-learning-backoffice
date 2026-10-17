package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repositorio Spring Data JPA para la entidad {@link GlobalParameter}.
 */
@Repository
public interface GlobalParameterRepository extends JpaRepository<GlobalParameter, UUID> {

    /**
     * Busca un parámetro global por su clave identificadora (ej: PAR-01).
     *
     * @param paramKey clave del parámetro
     * @return Optional con la entidad si existe, o vacío si no se encuentra
     */
    Optional<GlobalParameter> findByParamKey(String paramKey);

    /**
     * Verifica si existe un parámetro con la clave dada.
     *
     * @param paramKey clave del parámetro
     * @return true si existe, false en caso contrario
     */
    boolean existsByParamKey(String paramKey);

    /**
     * Finds the global parameters whose key is in the given collection.
     *
     * @param paramKeys keys to look for
     * @return matching global parameters
     */
    List<GlobalParameter> findByParamKeyIn(Collection<String> paramKeys);
}
