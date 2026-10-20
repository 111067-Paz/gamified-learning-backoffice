package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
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
     * Retrieves the entire change history ordered by updated date descending.
     *
     * @return complete list of changes ordered descending
     */
    List<GlobalParameterHistory> findAllByOrderByUpdatedAtDesc();
}
