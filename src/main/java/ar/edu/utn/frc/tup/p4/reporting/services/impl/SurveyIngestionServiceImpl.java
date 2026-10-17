package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummaryId;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyIngestionService;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveySubmittedParser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default {@link SurveyIngestionService} implementation.
 */
@Service
@RequiredArgsConstructor
public class SurveyIngestionServiceImpl implements SurveyIngestionService {

    /** Constant representing three stars. */
    private static final int THREE_STARS = 3;

    /** Constant representing four stars. */
    private static final int FOUR_STARS = 4;

    /** Constant representing five stars. */
    private static final int FIVE_STARS = 5;

    /** Aggregated counts repository. */
    private final SurveySummaryRepository surveySummaryRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void record(SurveySubmittedParser.SurveyAnswered answered) {
        if (answered == null || answered.courseId() == null || answered.dimension() == null) {
            return;
        }
        SurveySummaryId id = new SurveySummaryId(answered.courseId(), answered.dimension());
        SurveySummary summary = surveySummaryRepository.findById(id).orElseGet(() -> newSummary(id));
        increment(summary, answered);
        surveySummaryRepository.save(summary);
    }

    private SurveySummary newSummary(SurveySummaryId id) {
        SurveySummary summary = new SurveySummary();
        summary.setCourseId(id.getCourseId());
        summary.setDimension(id.getDimension());
        return summary;
    }

    private void increment(SurveySummary summary, SurveySubmittedParser.SurveyAnswered answered) {
        if (answered.abstention()) {
            summary.setAbstentions(summary.getAbstentions() + 1);
            return;
        }
        switch (answered.stars()) {
            case 1 -> summary.setOneStar(summary.getOneStar() + 1);
            case 2 -> summary.setTwoStars(summary.getTwoStars() + 1);
            case THREE_STARS -> summary.setThreeStars(summary.getThreeStars() + 1);
            case FOUR_STARS -> summary.setFourStars(summary.getFourStars() + 1);
            case FIVE_STARS -> summary.setFiveStars(summary.getFiveStars() + 1);
            default -> summary.setAbstentions(summary.getAbstentions() + 1);
        }
    }
}
