package ar.edu.utn.frc.tup.p4.configs.security;

/**
 * Person permissions of the Backoffice, as declared in {@code registry/services.yml} of
 * Compose. Every code is {@code segment.entity.action}; the platform ones are only held
 * by accounts without organization.
 */
public final class BackofficePermissions {

    /** Run and view reports, templates, the teacher panel and KPIs (organization). */
    public static final String REPORTS_READ = "backoffice.reports.read";

    /** Create, edit and delete templates and generate exports (organization). */
    public static final String REPORTS_WRITE = "backoffice.reports.write";

    /** List the performance alerts of the organization (organization). */
    public static final String ALERTS_READ = "backoffice.alerts.read";

    /** Resolve and notify alerts and edit their thresholds (organization). */
    public static final String ALERTS_WRITE = "backoffice.alerts.write";

    /** View the satisfaction indicators (organization). */
    public static final String CSAT_READ = "backoffice.csat.read";

    /** View the freshness and ingestion statistics (organization). */
    public static final String INGESTION_READ = "backoffice.ingestion.read";

    /** View the administrative audit log (platform). */
    public static final String AUDIT_READ = "backoffice.audit.read";

    /** Read the parameters of an organization and of its courses (organization). */
    public static final String PARAMETERS_READ = "backoffice.parameters.read";

    /** Read the global system parameters and their definitions (platform). */
    public static final String GLOBAL_PARAMETERS_READ = "backoffice.global-parameters.read";

    /** Edit parameters, definitions and defaults (platform). */
    public static final String PARAMETERS_WRITE = "backoffice.parameters.write";

    /** Edit the SYS system settings (platform). */
    public static final String SETTINGS_WRITE = "backoffice.settings.write";

    /** Manage LLM providers, credentials, models and calibration (platform). */
    public static final String LLM_WRITE = "backoffice.llm.write";

    /** Manage the global Git installation and repository (platform). */
    public static final String GIT_WRITE = "backoffice.git.write";

    /** Constants holder: it must not be instantiated. */
    private BackofficePermissions() {
    }
}
