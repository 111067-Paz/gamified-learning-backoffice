package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.SurveySummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.CourseSurveyCounts;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.SurveyCounts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

// The scope is applied to the current transaction (SET LOCAL, see V20), so the
// resolver must run inside this read-only transaction and before any read.
// Only this class is transactional: PAR-18 and the freshness are read apart,
// because a missing parameter inside an open transaction would end in a 500.
/**
 * Implementation of {@link SurveySummaryQuery} over the survey summary table.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SurveySummaryQueryImpl implements SurveySummaryQuery {

    /** Decides and applies the scope of the caller. */
    private final ReportScopeResolver reportScopeResolver;

    /** Stored survey counts. */
    private final SurveySummaryRepository surveySummaryRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<SurveyCounts> findCourseCounts(String courseId) {
        String cleanCourseId = courseId.trim();
        reportScopeResolver.resolve(cleanCourseId);
        return surveySummaryRepository.findByCourseIdAndDimension(cleanCourseId, SurveyDimension.COURSE)
                .map(SurveySummary::toCounts);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<CourseSurveyCounts> findPlatformCounts() {
        reportScopeResolver.resolve(null);
        return surveySummaryRepository.findByDimensionOrderByCourseIdAsc(SurveyDimension.COURSE).stream()
                .map(summary -> new CourseSurveyCounts(summary.getCourseId(), summary.toCounts()))
                .toList();
    }
}
