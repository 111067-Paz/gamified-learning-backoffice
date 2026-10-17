package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;

/**
 * Normalized survey answer record for course and content dimensions.
 *
 * @param courseId course identifier
 * @param dimension survey dimension (COURSE or CONTENT)
 * @param stars star rating 1 to 5, or 0 if abstained
 * @param abstention whether the student chose to abstain
 */
public record SurveyAnswered(
        String courseId,
        SurveyDimension dimension,
        int stars,
        boolean abstention
) { }
