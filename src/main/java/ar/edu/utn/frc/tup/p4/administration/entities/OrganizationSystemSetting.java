package ar.edu.utn.frc.tup.p4.administration.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Organization-specific override of a system-setting default. */
@Entity
@Table(name = "organization_system_setting", schema = "administration", uniqueConstraints = {
        @UniqueConstraint(name = "uq_organization_system_setting_org_key",
                columnNames = {"organization_id", "setting_key"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrganizationSystemSetting {

    /** Technical identifier. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Owning organization from the trusted Gateway context. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Key of the system-setting default. */
    @Column(name = "setting_key", nullable = false, updatable = false, length = 10)
    private String settingKey;

    /** Current organization-specific value in the same format as the default. */
    @Column(name = "`value`", nullable = false, columnDefinition = "TEXT")
    private String value;

    /** Organization-specific version. */
    @Column(name = "version", nullable = false)
    private Integer version;

    /** Author of the latest organization-specific change. */
    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    /** UTC instant of the latest organization-specific change. */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
