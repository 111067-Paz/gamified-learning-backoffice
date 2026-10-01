package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

/** Whether a CSAT KPI shows its values, or the reason they are hidden. */
public enum KpiStatus {

    /** The values are shown. */
    AVAILABLE,

    /** Fewer answers than PAR-18: the values stay hidden to protect anonymity. */
    INSUFFICIENT_SAMPLE,

    /** Enough answers, but the PROFESSOR waits for the course to close (RF-ENC-13). */
    AVAILABLE_AFTER_COURSE_CLOSE,

    /** No survey summary reached the Backoffice (T02 did not deliver it). */
    NO_DATA
}
