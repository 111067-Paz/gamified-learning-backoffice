package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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
     * Reads the version right before each given row: the highest one below
     * it, of the same parameter. One query for a whole audit page, and it
     * grows with the page, not with the history of each parameter.
     *
     * @param rowIds ids of the history rows of one page
     * @return the previous version of each row that has one
     */
    @Query("SELECT DISTINCT prior FROM GlobalParameterHistory prior, GlobalParameterHistory changed "
            + "WHERE changed.id IN :rowIds AND prior.paramKey = changed.paramKey "
            + "AND prior.version = (SELECT MAX(earlier.version) FROM GlobalParameterHistory earlier "
            + "WHERE earlier.paramKey = changed.paramKey AND earlier.version < changed.version)")
    List<GlobalParameterHistory> findPreviousVersionsOf(@Param("rowIds") Collection<UUID> rowIds);
}
