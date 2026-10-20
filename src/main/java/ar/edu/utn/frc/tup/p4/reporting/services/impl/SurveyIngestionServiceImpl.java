package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyAnswered;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyIngestionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default {@link SurveyIngestionService} implementation.
 * Uses atomic DB upserts to prevent lost updates during ingestion.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SurveyIngestionServiceImpl implements SurveyIngestionService {

    /** Aggregated counts repository. */
    private final SurveySummaryRepository surveySummaryRepository;

    /** Database transaction scope coordinator. */
    private final TenantContext tenantContext;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void record(SurveyAnswered answered) {
        if (answered == null || answered.courseId() == null || answered.dimension() == null) {
            return;
        }
        tenantContext.apply(ReportScope.forOrganization(answered.organizationId()));
        int affected = surveySummaryRepository.upsertAnswer(answered);
        if (affected == 0) {
            log.info("Survey answer ignored for closed survey courseId={} dimension={}",
                    answered.courseId(), answered.dimension());
        }
    }
}
