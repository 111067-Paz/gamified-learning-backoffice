package ar.edu.utn.frc.tup.p4.administration.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entidad JPA que representa un parámetro global de configuración de la plataforma (US-01 / RF-CFG-04).
 * Almacenada en el esquema lógico administration.
 */
@Entity
@Table(name = "global_parameter", schema = "administration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GlobalParameter {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "param_key", nullable = false, unique = true, length = 50)
    private String paramKey;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    // No columnDefinition: forcing "jsonb" here is Postgres-only SQL and breaks
    // schema generation on H2 in tests (Flyway is disabled there). JdbcTypeCode
    // already picks the right native type per dialect (jsonb on Postgres, JSON on H2).
    // Backticks force Hibernate to quote the identifier: H2 2.x reserved "value" as
    // a keyword (it wasn't reserved on Postgres nor on H2 1.4), so schema generation
    // fails on H2 unless the name is quoted. Quoting is a no-op for the real
    // Postgres table already created by V2__global_parameter.sql.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "`value`", nullable = false)
    private Object value;

    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "value_type", nullable = false, length = 20)
    private String valueType;

    @Column(name = "consumers", columnDefinition = "TEXT")
    private String consumers;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
