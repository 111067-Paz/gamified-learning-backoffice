package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

/** Who looks at the CSAT KPIs; it decides which anonymity rules apply (HU13). */
public enum KpiViewer {

    /** Platform administrator: sees every course once its sample is enough. */
    ADMIN,

    /** Teacher: sees only its own closed courses with enough answers (RF-ENC-13). */
    PROFESSOR
}
