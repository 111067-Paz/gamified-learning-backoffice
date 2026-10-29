package ar.edu.utn.frc.tup.p4.administration.services.audit;

/**
 * Kinds of entity an administrative audit entry can be about: the
 * {@code entity_type} of GET /audit (HU20, S3-13). The front reads them to
 * name and group the entries, so they are a closed vocabulary.
 */
public final class AuditEntityTypes {

    /** A global parameter PAR-XX, read from the parameter history. */
    public static final String GLOBAL_PARAMETER = "GLOBAL_PARAMETER";

    /** A parameter definition of the catalogue (HU18); served once V35 lands. */
    public static final String PARAMETER_DEFINITION = "PARAMETER_DEFINITION";

    /** A system setting SYS-XX (HU19); served once its history is stored. */
    public static final String SYSTEM_SETTING = "SYSTEM_SETTING";

    private AuditEntityTypes() {
    }
}
