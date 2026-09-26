package ar.edu.utn.frc.tup.p4.administration.entities.llm;

/** Lifecycle state of an LLM model (HU04, HU05, HU07). */
public enum LlmModelStatus {

    /**
     * Just registered: it cannot be activated until it passes the golden set
     * review.
     */
    PENDING_REVIEW,

    /** Review within the PAR-14 tolerance: it can be activated. */
    APPROVED,

    /**
     * Review out of tolerance, or drift detected while active: it cannot be
     * activated.
     */
    REJECTED,

    /** The model in use for its function. Only one per function. */
    ACTIVE,

    /**
     * Previously active and still homologated: it can be activated again or
     * used as fallback.
     */
    RESERVE,

    /** Withdrawn from the catalog. Terminal state. */
    RETIRED
}
