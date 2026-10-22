package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Repository for organization-specific parameter history. */
@Repository
public interface OrganizationParameterHistoryRepository extends JpaRepository<OrganizationParameterHistory, UUID> {

    /** Reads one organization's history in ascending version order. */
    List<OrganizationParameterHistory> findAllByOrganizationIdAndParamKeyOrderByVersionAsc(
            UUID organizationId, String paramKey);
}
