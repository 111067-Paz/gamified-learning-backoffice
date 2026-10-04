package ar.edu.utn.frc.tup.p4.reporting.entities;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Saved template of a dynamic report (US-15). It is private to its owner and
 * holds configuration only: the definition of the report as a JSON document,
 * never a student, a survey answer or a result.
 */
@Entity
@Table(name = "report_template", schema = "reporting")
@Getter
@Setter
@NoArgsConstructor
public class ReportTemplate {

    /** Maximum character length of the owner identifier. */
    private static final int OWNER_ID_LENGTH = 64;

    /** Maximum character length of the template name. */
    private static final int NAME_LENGTH = 100;

    /** Maximum character length of the course identifier. */
    private static final int COURSE_ID_LENGTH = 64;

    /** Identifier, assigned by the database. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** User who owns the template: the only one who can read or change it. */
    @Column(name = "owner_id", nullable = false, updatable = false, length = OWNER_ID_LENGTH)
    private String ownerId;

    /** Name given by the owner. */
    @Column(name = "name", nullable = false, length = NAME_LENGTH)
    private String name;

    /** Course the template belongs to, or null for the platform. */
    @Column(name = "course_id", length = COURSE_ID_LENGTH)
    private String courseId;

    // No columnDefinition: JdbcTypeCode picks the native JSON type of each
    // dialect (jsonb on PostgreSQL, JSON on H2), as GlobalParameter does.
    /** Definition of the report as a JSON document. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "config", nullable = false)
    private JsonNode config;

    /** True when the owner marked the template as favorite. */
    @Column(name = "is_favorite", nullable = false)
    private boolean favorite;
}
