package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Repositorio Spring Data JPA para la entidad {@link GlobalParameterHistory}.
 * The specifications back the filters of the administrative audit (GET /audit).
 */
@Repository
public interface GlobalParameterHistoryRepository extends JpaRepository<GlobalParameterHistory, UUID>,
        JpaSpecificationExecutor<GlobalParameterHistory> {

    /**
     * Recupera el historial cronológico de cambios de un parámetro.
     *
     * @param paramKey clave del parámetro
     * @return lista de registros históricos ordenados por versión ascendente
     */
    List<GlobalParameterHistory> findByParamKeyOrderByVersionAsc(String paramKey);

    /**
     * Reads every version of several parameters in one query, so the audit
     * can find the value before each change without one query per row.
     *
     * @param paramKeys keys of the parameters
     * @return every history row of those keys, in no particular order
     */
    List<GlobalParameterHistory> findByParamKeyIn(Collection<String> paramKeys);
}
