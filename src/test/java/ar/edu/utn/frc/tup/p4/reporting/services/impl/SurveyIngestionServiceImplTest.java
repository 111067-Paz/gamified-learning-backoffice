package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.SurveyAnswered;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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

    private SurveyIngestionServiceImpl ingestionService;

    @BeforeEach
    void setUp() {
        ingestionService = new SurveyIngestionServiceImpl(repository);
    }

    @Test
    @DisplayName("record with null answer does nothing")
    void record_whenAnswerIsNull_doesNothing() {
        // GIVEN
        SurveyAnswered answered = null;

        // WHEN
        ingestionService.record(answered);

        // THEN
        verifyNoInteractions(repository);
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
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("record when row exists performs atomic increment for stars")
    void record_whenRowExists_performsAtomicIncrementForStars() {
        // GIVEN
        when(repository.incrementOneStar("COH-1", SurveyDimension.COURSE)).thenReturn(1);
        when(repository.incrementTwoStars("COH-2", SurveyDimension.COURSE)).thenReturn(1);
        when(repository.incrementThreeStars("COH-3", SurveyDimension.COURSE)).thenReturn(1);
        when(repository.incrementFourStars("COH-4", SurveyDimension.COURSE)).thenReturn(1);
        when(repository.incrementFiveStars("COH-5", SurveyDimension.COURSE)).thenReturn(1);

        // WHEN
        ingestionService.record(new SurveyAnswered("COH-1", SurveyDimension.COURSE, 1, false));
        ingestionService.record(new SurveyAnswered("COH-2", SurveyDimension.COURSE, 2, false));
        ingestionService.record(new SurveyAnswered("COH-3", SurveyDimension.COURSE, 3, false));
        ingestionService.record(new SurveyAnswered("COH-4", SurveyDimension.COURSE, 4, false));
        ingestionService.record(new SurveyAnswered("COH-5", SurveyDimension.COURSE, 5, false));

        // THEN
        verify(repository).incrementOneStar("COH-1", SurveyDimension.COURSE);
        verify(repository).incrementTwoStars("COH-2", SurveyDimension.COURSE);
        verify(repository).incrementThreeStars("COH-3", SurveyDimension.COURSE);
        verify(repository).incrementFourStars("COH-4", SurveyDimension.COURSE);
        verify(repository).incrementFiveStars("COH-5", SurveyDimension.COURSE);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("record when row exists performs atomic increment for abstention")
    void record_whenRowExists_performsAtomicIncrementForAbstention() {
        // GIVEN
        when(repository.incrementAbstentions("COH-1", SurveyDimension.COURSE)).thenReturn(1);

        // WHEN
        ingestionService.record(new SurveyAnswered("COH-1", SurveyDimension.COURSE, 0, true));

        // THEN
        verify(repository).incrementAbstentions("COH-1", SurveyDimension.COURSE);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("record when row does not exist inserts initial row for stars")
    void record_whenRowDoesNotExist_insertsInitialRowForStars() {
        // GIVEN
        when(repository.incrementThreeStars("COH-3", SurveyDimension.COURSE)).thenReturn(0);
        ArgumentCaptor<SurveySummary> captor = ArgumentCaptor.forClass(SurveySummary.class);

        // WHEN
        ingestionService.record(new SurveyAnswered("COH-3", SurveyDimension.COURSE, 3, false));

        // THEN
        verify(repository).saveAndFlush(captor.capture());
        SurveySummary saved = captor.getValue();
        assertEquals("COH-3", saved.getCourseId());
        assertEquals(SurveyDimension.COURSE, saved.getDimension());
        assertEquals(1, saved.getThreeStars());
        assertEquals(0, saved.getAbstentions());
        assertFalse(saved.isSurveyClosed());
    }

    @Test
    @DisplayName("record when row does not exist inserts initial row for one and two stars")
    void record_whenRowDoesNotExist_insertsInitialRowForOneAndTwoStars() {
        // GIVEN
        when(repository.incrementOneStar("COH-1", SurveyDimension.COURSE)).thenReturn(0);
        when(repository.incrementTwoStars("COH-2", SurveyDimension.COURSE)).thenReturn(0);
        ArgumentCaptor<SurveySummary> captor = ArgumentCaptor.forClass(SurveySummary.class);

        // WHEN
        ingestionService.record(new SurveyAnswered("COH-1", SurveyDimension.COURSE, 1, false));
        ingestionService.record(new SurveyAnswered("COH-2", SurveyDimension.COURSE, 2, false));

        // THEN
        verify(repository, times(2)).saveAndFlush(captor.capture());
        SurveySummary saved1 = captor.getAllValues().get(0);
        assertEquals(1, saved1.getOneStar());
        SurveySummary saved2 = captor.getAllValues().get(1);
        assertEquals(1, saved2.getTwoStars());
    }

    @Test
    @DisplayName("record when row does not exist inserts initial row for four and five stars")
    void record_whenRowDoesNotExist_insertsInitialRowForFourAndFiveStars() {
        // GIVEN
        when(repository.incrementFourStars("COH-4", SurveyDimension.COURSE)).thenReturn(0);
        when(repository.incrementFiveStars("COH-5", SurveyDimension.COURSE)).thenReturn(0);
        ArgumentCaptor<SurveySummary> captor = ArgumentCaptor.forClass(SurveySummary.class);

        // WHEN
        ingestionService.record(new SurveyAnswered("COH-4", SurveyDimension.COURSE, 4, false));
        ingestionService.record(new SurveyAnswered("COH-5", SurveyDimension.COURSE, 5, false));

        // THEN
        verify(repository, times(2)).saveAndFlush(captor.capture());
        SurveySummary saved4 = captor.getAllValues().get(0);
        assertEquals(1, saved4.getFourStars());
        SurveySummary saved5 = captor.getAllValues().get(1);
        assertEquals(1, saved5.getFiveStars());
    }

    @Test
    @DisplayName("record when row does not exist inserts initial row for abstentions")
    void record_whenRowDoesNotExist_insertsInitialRowForAbstentions() {
        // GIVEN
        when(repository.incrementAbstentions("COH-1", SurveyDimension.CONTENT)).thenReturn(0);
        ArgumentCaptor<SurveySummary> captor = ArgumentCaptor.forClass(SurveySummary.class);

        // WHEN
        ingestionService.record(new SurveyAnswered("COH-1", SurveyDimension.CONTENT, 0, true));

        // THEN
        verify(repository).saveAndFlush(captor.capture());
        SurveySummary saved = captor.getValue();
        assertEquals("COH-1", saved.getCourseId());
        assertEquals(SurveyDimension.CONTENT, saved.getDimension());
        assertEquals(1, saved.getAbstentions());
        assertEquals(0, saved.getOneStar());
    }

    @Test
    @DisplayName("record when concurrent insert collides catches exception and retries atomic increment")
    void record_whenConcurrentInsertCollision_retriesAtomicIncrement() {
        // GIVEN
        when(repository.incrementFiveStars("COH-1", SurveyDimension.COURSE)).thenReturn(0, 1);
        when(repository.saveAndFlush(any(SurveySummary.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key violation"));

        // WHEN
        ingestionService.record(new SurveyAnswered("COH-1", SurveyDimension.COURSE, 5, false));

        // THEN
        verify(repository, times(2)).incrementFiveStars("COH-1", SurveyDimension.COURSE);
    }
}
