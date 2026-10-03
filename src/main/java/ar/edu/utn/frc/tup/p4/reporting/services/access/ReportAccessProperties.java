package ar.edu.utn.frc.tup.p4.reporting.services.access;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the report access control (#311, reporting.access prefix).
 */
@Getter
@Setter
@NoArgsConstructor
@Validated
@Component
@ConfigurationProperties(prefix = "reporting.access")
public class ReportAccessProperties {

    /** Whether the PostgreSQL row level security context is applied (off on H2). */
    private boolean rlsEnabled = true;

    /** Whether T02 answers the teacher membership; off means fail-closed. */
    private boolean t02MembershipEnabled;

    /** Role of report reads (V20); empty when the database user cannot use it. */
    private String rlsRole = "backoffice_rls";
}
