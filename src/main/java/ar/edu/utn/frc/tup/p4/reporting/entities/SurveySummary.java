package ar.edu.utn.frc.tup.p4.reporting.entities;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.SurveyCounts;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Survey aggregate of one course and dimension behind the CSAT KPIs (HU13).
 * Counts only: no author, no teacher and no date or time (RF-ENC-04).
 */
@Entity
@Table(name = "survey_summary", schema = "reporting")
@IdClass(SurveySummaryId.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SurveySummary {

    /** Maximum character length of the course identifier. */
    private static final int COURSE_ID_LENGTH = 64;

    /** Maximum character length of the dimension name. */
    private static final int DIMENSION_LENGTH = 16;

    /** Course the survey belongs to. */
    @Id
    @Column(name = "course_id", nullable = false, updatable = false, length = COURSE_ID_LENGTH)
    private String courseId;

    /** What the survey asks about. */
    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "dimension", nullable = false, updatable = false, length = DIMENSION_LENGTH)
    private SurveyDimension dimension;

    /** Organization that owns the course survey aggregate. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId = OrganizationContext.TUP_ORGANIZATION_ID;

    /** Answers with 1 star. */
    @Column(name = "one_star", nullable = false)
    private int oneStar;

    /** Answers with 2 stars. */
    @Column(name = "two_stars", nullable = false)
    private int twoStars;

    /** Answers with 3 stars. */
    @Column(name = "three_stars", nullable = false)
    private int threeStars;

    /** Answers with 4 stars. */
    @Column(name = "four_stars", nullable = false)
    private int fourStars;

    /** Answers with 5 stars. */
    @Column(name = "five_stars", nullable = false)
    private int fiveStars;

    /** Students who chose not to answer. */
    @Column(name = "abstentions", nullable = false)
    private int abstentions;

    /** Whether the survey ended and no more answers will come. */
    @Column(name = "survey_closed", nullable = false)
    private boolean surveyClosed;

    /**
     * Compatibility constructor for survey aggregates created before organization context existed.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @param oneStar one-star answer count
     * @param twoStars two-star answer count
     * @param threeStars three-star answer count
     * @param fourStars four-star answer count
     * @param fiveStars five-star answer count
     * @param abstentions abstention count
     * @param surveyClosed whether the survey is closed
     */
    public SurveySummary(String courseId, SurveyDimension dimension, int oneStar, int twoStars,
                         int threeStars, int fourStars, int fiveStars, int abstentions, boolean surveyClosed) {
        this(courseId, dimension, OrganizationContext.TUP_ORGANIZATION_ID, oneStar, twoStars, threeStars,
                fourStars, fiveStars, abstentions, surveyClosed);
    }

    /**
     * Turns the stored counts into the input of the KPI calculation.
     *
     * @return the counts, with the closed flag as the survey state
     */
    public SurveyCounts toCounts() {
        return new SurveyCounts(oneStar, twoStars, threeStars, fourStars, fiveStars, abstentions,
                surveyClosed);
    }
}
