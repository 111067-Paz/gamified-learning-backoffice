package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.SurveyAnswered;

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
