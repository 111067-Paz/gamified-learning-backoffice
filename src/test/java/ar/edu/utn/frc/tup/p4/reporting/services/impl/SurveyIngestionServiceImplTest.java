package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveyAnswered;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SurveyIngestionServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@DisplayName("SurveyIngestionServiceImpl unit tests")
class SurveyIngestionServiceImplTest {

    @Mock
    private SurveySummaryRepository repository;

    @Mock
    private TenantContext tenantContext;

    private SurveyIngestionServiceImpl ingestionService;

    @BeforeEach
    void setUp() {
        ingestionService = new SurveyIngestionServiceImpl(repository, tenantContext);
    }

    @Test
    @DisplayName("record with null answer does nothing")
    void record_whenAnswerIsNull_doesNothing() {
        // GIVEN
        SurveyAnswered answered = null;

        // WHEN
        ingestionService.record(answered);

        // THEN
        verifyNoInteractions(repository, tenantContext);
    }

    @Test
    @DisplayName("record with null courseId or dimension does nothing")
    void record_whenCourseOrDimensionNull_doesNothing() {
        // GIVEN
        SurveyAnswered nullCourse = new SurveyAnswered(null, SurveyDimension.COURSE, 5, false);
        SurveyAnswered nullDim = new SurveyAnswered("COH-1", null, 5, false);

        // WHEN
        ingestionService.record(nullCourse);
        ingestionService.record(nullDim);

        // THEN
        verifyNoInteractions(repository, tenantContext);
    }

    @Test
    @DisplayName("record when valid star answer invokes atomic upsert on repository")
    void record_whenValidStarAnswer_invokesUpsertAnswer() {
        // GIVEN
        SurveyAnswered answered = new SurveyAnswered("COH-1", SurveyDimension.COURSE, 5, false).withOrganizationId(TestOrganizations.ORGANIZATION_ID);

        // WHEN
        ingestionService.record(answered);

        // THEN
        InOrder inOrder = inOrder(tenantContext, repository);
        inOrder.verify(tenantContext).apply(ReportScope.forOrganization(TestOrganizations.ORGANIZATION_ID));
        inOrder.verify(repository).upsertAnswer(answered);
    }

    @Test
    @DisplayName("record when abstention answer invokes atomic upsert on repository")
    void record_whenAbstentionAnswer_invokesUpsertAnswer() {
        // GIVEN
        SurveyAnswered answered = new SurveyAnswered("COH-2", SurveyDimension.CONTENT, 0, true).withOrganizationId(TestOrganizations.ORGANIZATION_ID);

        // WHEN
        ingestionService.record(answered);

        // THEN
        InOrder inOrder = inOrder(tenantContext, repository);
        inOrder.verify(tenantContext).apply(ReportScope.forOrganization(TestOrganizations.ORGANIZATION_ID));
        inOrder.verify(repository).upsertAnswer(answered);
    }

    @Test
    @DisplayName("record rejects an answer without organization instead of assigning one")
    void record_whenAnswerHasNoOrganization_isRejected() {
        // GIVEN
        SurveyAnswered answered = new SurveyAnswered("COH-4", SurveyDimension.COURSE, 5, false);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> ingestionService.record(answered));
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("record when survey is closed returns 0 affected rows and completes normally")
    void record_whenSurveyIsClosed_completesNormally() {
        // GIVEN
        SurveyAnswered answered = new SurveyAnswered("COH-3", SurveyDimension.COURSE, 4, false).withOrganizationId(TestOrganizations.ORGANIZATION_ID);
        when(repository.upsertAnswer(answered)).thenReturn(0);

        // WHEN
        ingestionService.record(answered);

        // THEN
        InOrder inOrder = inOrder(tenantContext, repository);
        inOrder.verify(tenantContext).apply(ReportScope.forOrganization(TestOrganizations.ORGANIZATION_ID));
        inOrder.verify(repository).upsertAnswer(answered);
    }
}
