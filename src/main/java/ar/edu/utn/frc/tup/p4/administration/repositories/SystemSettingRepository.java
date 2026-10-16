package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.SystemSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repository of the system settings (HU19), keyed by setting key.
 */
@Repository
public interface SystemSettingRepository extends JpaRepository<SystemSetting, String> {

    /**
     * Lists every setting in key order (SYS-01 first).
     *
     * @return the settings, never null
     */
    List<SystemSetting> findAllByOrderBySettingKeyAsc();
}
