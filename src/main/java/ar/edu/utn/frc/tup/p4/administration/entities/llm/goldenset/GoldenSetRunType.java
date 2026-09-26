package ar.edu.utn.frc.tup.p4.administration.entities.llm.goldenset;

/** Kind of golden set review run. */
public enum GoldenSetRunType {

    /**
     * Review of a candidate model before it can be approved (HU06, HU07
     * CA1-CA2).
     */
    CANDIDATE_REVIEW,

    /** Periodic review of the active model to detect drift (HU07 CA3). */
    PERIODIC_DRIFT
}
