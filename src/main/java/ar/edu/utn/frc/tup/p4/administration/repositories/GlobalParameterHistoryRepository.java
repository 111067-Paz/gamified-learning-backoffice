package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for the {@link GlobalParameterHistory} entity.
 * The specifications back the filters of the administrative audit (GET /audit).
 */
@Repository
public interface GlobalParameterHistoryRepository extends JpaRepository<GlobalParameterHistory, UUID>,
        JpaSpecificationExecutor<GlobalParameterHistory> {

    /**
     * Retrieves the chronological change history of a parameter.
     *
     * @param paramKey parameter key
     * @return list of history records ordered by ascending version
     */
    List<GlobalParameterHistory> findByParamKeyOrderByVersionAsc(String paramKey);

    /**
     * Retrieves one page of the change history of a parameter, newest first.
     *
     * @param paramKey parameter key
     * @param pageable page and size to read
     * @return page of history records ordered by descending version
     */
    Page<GlobalParameterHistory> findByParamKeyOrderByVersionDesc(String paramKey, Pageable pageable);

    /**
     * Reads the version right before a given one of a parameter.
     *
     * @param paramKey parameter key
     * @param version version the predecessor must be lower than
     * @return the highest-version row below the given version, if any
     */
    Optional<GlobalParameterHistory> findTopByParamKeyAndVersionLessThanOrderByVersionDesc(
            String paramKey, Integer version);

    /**
     * Retrieves the entire change history, newest first, with a stable order
     * for rows that share the same updated date.
     *
     * @return complete list ordered by date desc, then key asc, then version desc
     */
    List<GlobalParameterHistory> findAllByOrderByUpdatedAtDescParamKeyAscVersionDesc();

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
