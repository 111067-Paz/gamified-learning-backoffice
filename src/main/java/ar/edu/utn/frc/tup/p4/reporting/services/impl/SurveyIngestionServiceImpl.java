package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.SurveyAnswered;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyIngestionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default {@link SurveyIngestionService} implementation.
 * Uses atomic DB increments to prevent lost updates during ingestion.
 * Assumes T02 partitions events by courseId to maintain order.
 */
@Slf4j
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
    public void record(SurveyAnswered answered) {
        if (answered == null || answered.courseId() == null || answered.dimension() == null) {
            return;
        }
        String courseId = answered.courseId();
        SurveyDimension dimension = answered.dimension();
        int updated = applyAtomicIncrement(courseId, dimension, answered.stars(), answered.abstention());
        if (updated == 0) {
            insertInitial(courseId, dimension, answered.stars(), answered.abstention());
        }
    }

    private int applyAtomicIncrement(String courseId, SurveyDimension dimension, int stars, boolean abstention) {
        if (abstention) {
            return surveySummaryRepository.incrementAbstentions(courseId, dimension);
        }
        return switch (stars) {
            case 1 -> surveySummaryRepository.incrementOneStar(courseId, dimension);
            case 2 -> surveySummaryRepository.incrementTwoStars(courseId, dimension);
            case THREE_STARS -> surveySummaryRepository.incrementThreeStars(courseId, dimension);
            case FOUR_STARS -> surveySummaryRepository.incrementFourStars(courseId, dimension);
            case FIVE_STARS -> surveySummaryRepository.incrementFiveStars(courseId, dimension);
            default -> 0;
        };
    }

    private void insertInitial(String courseId, SurveyDimension dimension, int stars, boolean abstention) {
        SurveySummary summary = new SurveySummary();
        summary.setCourseId(courseId);
        summary.setDimension(dimension);
        if (abstention) {
            summary.setAbstentions(1);
        } else {
            switch (stars) {
                case 1 -> summary.setOneStar(1);
                case 2 -> summary.setTwoStars(1);
                case THREE_STARS -> summary.setThreeStars(1);
                case FOUR_STARS -> summary.setFourStars(1);
                case FIVE_STARS -> summary.setFiveStars(1);
                default -> { }
            }
        }
        try {
            surveySummaryRepository.saveAndFlush(summary);
        } catch (DataIntegrityViolationException ex) {
            log.debug("Concurrent insert for courseId={} dimension={}: retrying atomic increment",
                    courseId, dimension);
            applyAtomicIncrement(courseId, dimension, stars, abstention);
        }
    }
}
