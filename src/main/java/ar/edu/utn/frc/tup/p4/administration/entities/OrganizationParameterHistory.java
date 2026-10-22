package ar.edu.utn.frc.tup.p4.administration.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/** Immutable organization-specific parameter history. */
@Entity
@Table(name = "organization_parameter_history", schema = "administration", uniqueConstraints = {
        @UniqueConstraint(name = "uq_organization_parameter_history_version",
                columnNames = {"organization_id", "param_key", "version"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrganizationParameterHistory {

    /** Technical identifier. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Owning organization from the trusted Gateway context. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Registry key of the global parameter definition. */
    @Column(name = "param_key", nullable = false, length = 50)
    private String paramKey;

    /** Value recorded by this organization-specific version. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Convert(converter = JsonValueConverter.class)
    @Column(name = "`value`", nullable = false)
    private Object value;

    /** Organization-specific version. */
    @Column(name = "version", nullable = false)
    private Integer version;

    /** Reason given for the change. */
    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    /** Author of the change. */
    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    /** UTC instant of the change. */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
