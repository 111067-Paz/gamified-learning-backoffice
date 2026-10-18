package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

/**
 * Service that ingests survey answers into the summary table.
 */
public interface SurveyIngestionService {

    /**
     * Records one survey answer into the aggregated counts.
     *
     * @param answered normalized survey answer
     */
    void record(SurveyAnswered answered);
}
