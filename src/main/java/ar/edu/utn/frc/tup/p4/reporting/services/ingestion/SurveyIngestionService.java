package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

/**
 * Records one survey answer into the aggregated
 * {@code survey_summary} table (HU24 / S3-32).
 */
public interface SurveyIngestionService {

    /**
     * Increments the answer counter inside its course and dimension.
     * @param answered normalized answer
     */
    void record(SurveySubmittedParser.SurveyAnswered answered);
}
