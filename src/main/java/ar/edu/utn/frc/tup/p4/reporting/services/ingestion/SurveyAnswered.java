package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;

import java.util.UUID;

/**
 * Normalized survey answer with trusted organization metadata.
 * @param courseId course identifier
 * @param dimension survey dimension
 * @param stars star rating
 * @param abstention whether the student abstained
 * @param organizationId organization resolved from the event
 */
public record SurveyAnswered(
        String courseId,
        SurveyDimension dimension,
        int stars,
        boolean abstention,
        UUID organizationId
) {

    /**
     * @param legacyCourseId course identifier
     * @param legacyDimension survey dimension
     * @param legacyStars star rating 1 to 5, or 0 if abstained
     * @param legacyAbstention whether the student chose to abstain
     */
    public SurveyAnswered(String legacyCourseId, SurveyDimension legacyDimension, int legacyStars,
                          boolean legacyAbstention) {
        this(legacyCourseId, legacyDimension, legacyStars, legacyAbstention,
                OrganizationContext.TUP_ORGANIZATION_ID);
    }

    /**
     * Adds the trusted organization resolved from the event envelope.
     *
     * @param resolvedOrganizationId organization from the trusted envelope
     * @return the answer with its resolved organization
     */
    public SurveyAnswered withOrganizationId(UUID resolvedOrganizationId) {
        UUID organization = resolvedOrganizationId == null
                ? OrganizationContext.TUP_ORGANIZATION_ID : resolvedOrganizationId;
        return new SurveyAnswered(courseId, dimension, stars, abstention, organization);
    }
}
