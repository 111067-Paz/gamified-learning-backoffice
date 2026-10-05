package ar.edu.utn.frc.tup.p4.reporting.services;

/**
 * Provider resolving the minimum CSAT sample size (HU14 / D-08).
 * Ensures individual student privacy under PAR-18.
 */
public interface MinimumSampleProvider {

    /**
     * Resolves the minimum sample size configured in PAR-18, or returns default 5.
     *
     * @return minimum required responses to publish satisfaction metrics
     */
    int getMinimumSample();
}
