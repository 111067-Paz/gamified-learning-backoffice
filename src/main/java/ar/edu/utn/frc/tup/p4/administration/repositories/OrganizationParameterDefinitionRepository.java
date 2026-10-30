package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence queries for organization-owned parameter definitions. */
public interface OrganizationParameterDefinitionRepository
        extends JpaRepository<OrganizationParameterDefinition, UUID> {

    /** Finds a definition only inside its owning organization. */
    Optional<OrganizationParameterDefinition> findByOrganizationIdAndParamKey(UUID organizationId, String paramKey);

    /** Lists definitions for one organization, ordered by key. */
    List<OrganizationParameterDefinition> findAllByOrganizationIdOrderByParamKeyAsc(UUID organizationId);

    /** Reads metadata for only the requested keys of one organization. */
    List<OrganizationParameterDefinition> findAllByOrganizationIdAndParamKeyIn(UUID organizationId,
                                                                               List<String> paramKeys);

    /** Lists active definitions of one classification for an organization. */
    List<OrganizationParameterDefinition> findAllByOrganizationIdAndParameterTypeAndStatusOrderByParamKeyAsc(
            UUID organizationId, String parameterType, String status);

    /** Lists definitions of one classification for an organization. */
    List<OrganizationParameterDefinition> findAllByOrganizationIdAndParameterTypeOrderByParamKeyAsc(
            UUID organizationId, String parameterType);
}
