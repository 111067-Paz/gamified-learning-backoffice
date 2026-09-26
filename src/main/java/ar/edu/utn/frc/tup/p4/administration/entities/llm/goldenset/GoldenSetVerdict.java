package ar.edu.utn.frc.tup.p4.administration.entities.llm.goldenset;

/** Outcome of a golden set run compared with the PAR-14 tolerance. */
public enum GoldenSetVerdict {

    /** Candidate within tolerance: the model becomes APPROVED. */
    APPROVED,

    /** Candidate out of tolerance: the model becomes REJECTED. */
    REJECTED,

    /** Active model still within tolerance: nothing changes. */
    WITHIN_TOLERANCE,

    /** Active model out of tolerance: the fallback model is activated. */
    DRIFT_DETECTED,

    /**
     * Active model out of tolerance but no fallback is available: it stays
     * active and an alert is raised.
     */
    DRIFT_DETECTED_NO_FALLBACK
}
