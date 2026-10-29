package ar.edu.utn.frc.tup.p4.administration.services.audit;

/**
 * Names of the administrative actions the Backoffice audits. The same name is
 * the event type on identity.audit.events and on GET /audit.
 */
public final class AuditActions {

    /** A global parameter got a new version. */
    public static final String PARAMETER_CHANGED = "PARAMETER_CHANGED";

    /** An ADMIN created a parameter definition from the catalogue (HU18). */
    public static final String PARAMETER_DEFINITION_CREATED = "PARAMETER_DEFINITION_CREATED";

    /** An ADMIN deprecated / removed a parameter definition or global parameter. */
    public static final String PARAMETER_DELETED = "PARAMETER_DELETED";

    /** A system setting (SYS-01..07) got a new value. */
    public static final String SYSTEM_SETTING_CHANGED = "SYSTEM_SETTING_CHANGED";

    private AuditActions() {
    }
}
