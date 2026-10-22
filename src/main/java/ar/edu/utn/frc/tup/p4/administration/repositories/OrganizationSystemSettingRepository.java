package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationSystemSetting;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repository for organization-specific system-setting values. */
@Repository
public interface OrganizationSystemSettingRepository extends JpaRepository<OrganizationSystemSetting, UUID> {

    /** Finds one setting without crossing tenant boundaries. */
    Optional<OrganizationSystemSetting> findByOrganizationIdAndSettingKey(UUID organizationId, String settingKey);

    /** Locks one setting before an update to prevent duplicate first overrides. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT setting FROM OrganizationSystemSetting setting "
            + "WHERE setting.organizationId = :organizationId AND setting.settingKey = :settingKey")
    Optional<OrganizationSystemSetting> findForUpdate(
            @Param("organizationId") UUID organizationId, @Param("settingKey") String settingKey);

    /** Lists only the overrides owned by one organization. */
    List<OrganizationSystemSetting> findAllByOrganizationId(UUID organizationId);
}
