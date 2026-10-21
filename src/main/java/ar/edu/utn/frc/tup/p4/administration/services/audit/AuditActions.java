package ar.edu.utn.frc.tup.p4.administration.services.audit;

/**
 * Names of the administrative actions the Backoffice audits. The same name is
 * the event type on identity.audit.events and on GET /audit.
 */
public final class AuditActions {

    /** A global parameter got a new version. */
    public static final String PARAMETER_CHANGED = "PARAMETER_CHANGED";

    /** A system setting (SYS-01..07) got a new value. */
    public static final String SYSTEM_SETTING_CHANGED = "SYSTEM_SETTING_CHANGED";

    private AuditActions() {
    }
}
