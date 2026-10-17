package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummaryId;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.SurveySubmittedParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Unit tests for {@link SurveyIngestionServiceImpl}.
 */
@Tag("unit")
@DisplayName("SurveyIngestionServiceImpl unit tests")
class SurveyIngestionServiceImplTest {

    private Map<SurveySummaryId, SurveySummary> storedById;
    private List<SurveySummary> savedSummaries;
    private SurveyIngestionServiceImpl ingestionService;

    @BeforeEach
    void setUp() {
        storedById = new HashMap<>();
        savedSummaries = new ArrayList<>();

        SurveySummaryRepository repository = (SurveySummaryRepository) Proxy.newProxyInstance(
                SurveySummaryRepository.class.getClassLoader(),
                new Class<?>[]{SurveySummaryRepository.class},
                (proxy, method, args) -> {
                    if ("findById".equals(method.getName())) {
                        SurveySummaryId id = (SurveySummaryId) args[0];
                        return Optional.ofNullable(storedById.get(id));
                    }
                    if ("save".equals(method.getName())) {
                        SurveySummary entity = (SurveySummary) args[0];
                        savedSummaries.add(entity);
                        storedById.put(new SurveySummaryId(entity.getCourseId(), entity.getDimension()), entity);
                        return entity;
                    }
                    return null;
                }
        );

        ingestionService = new SurveyIngestionServiceImpl(repository);
    }

    @Test
    @DisplayName("record with null answer does nothing")
    void record_whenAnswerIsNull_doesNothing() {
        // GIVEN
        SurveySubmittedParser.SurveyAnswered answered = null;

        // WHEN
        ingestionService.record(answered);

        // THEN
        assertEquals(0, savedSummaries.size());
    }

    @Test
    @DisplayName("record with null courseId or dimension does nothing")
    void record_whenCourseOrDimensionNull_doesNothing() {
        // GIVEN
        SurveySubmittedParser.SurveyAnswered nullCourse =
                new SurveySubmittedParser.SurveyAnswered(null, SurveyDimension.COURSE, 5, false);
        SurveySubmittedParser.SurveyAnswered nullDim =
                new SurveySubmittedParser.SurveyAnswered("COH-1", null, 5, false);

        // WHEN
        ingestionService.record(nullCourse);
        ingestionService.record(nullDim);

        // THEN
        assertEquals(0, savedSummaries.size());
    }

    @Test
    @DisplayName("record on non-existing row initializes counts and increments corresponding star")
    void record_whenRowDoesNotExist_createsNewRowAndIncrementsStar() {
        for (int star = 1; star <= 5; star++) {
            // GIVEN
            String course = "COH-" + star;
            SurveySubmittedParser.SurveyAnswered ans =
                    new SurveySubmittedParser.SurveyAnswered(course, SurveyDimension.COURSE, star, false);

            // WHEN
            ingestionService.record(ans);

            // THEN
            SurveySummary saved = storedById.get(new SurveySummaryId(course, SurveyDimension.COURSE));
            assertNotNull(saved);
            assertEquals(star == 1 ? 1 : 0, saved.getOneStar());
            assertEquals(star == 2 ? 1 : 0, saved.getTwoStars());
            assertEquals(star == 3 ? 1 : 0, saved.getThreeStars());
            assertEquals(star == 4 ? 1 : 0, saved.getFourStars());
            assertEquals(star == 5 ? 1 : 0, saved.getFiveStars());
            assertEquals(0, saved.getAbstentions());
            assertFalse(saved.isSurveyClosed());
        }
    }

    @Test
    @DisplayName("record on existing row increments existing star counters")
    void record_whenRowExists_incrementsExistingCounts() {
        // GIVEN
        SurveySummary existing = new SurveySummary();
        existing.setCourseId("COH-EXISTING");
        existing.setDimension(SurveyDimension.CONTENT);
        existing.setOneStar(1);
        existing.setTwoStars(2);
        existing.setThreeStars(3);
        existing.setFourStars(4);
        existing.setFiveStars(5);
        existing.setAbstentions(6);
        storedById.put(new SurveySummaryId("COH-EXISTING", SurveyDimension.CONTENT), existing);

        SurveySubmittedParser.SurveyAnswered ans =
                new SurveySubmittedParser.SurveyAnswered("COH-EXISTING", SurveyDimension.CONTENT, 5, false);

        // WHEN
        ingestionService.record(ans);

        // THEN
        assertEquals(1, existing.getOneStar());
        assertEquals(2, existing.getTwoStars());
        assertEquals(3, existing.getThreeStars());
        assertEquals(4, existing.getFourStars());
        assertEquals(6, existing.getFiveStars());
        assertEquals(6, existing.getAbstentions());
    }

    @Test
    @DisplayName("record with abstention increments abstentions counter")
    void record_whenAbstentionTrue_incrementsAbstentions() {
        // GIVEN
        SurveySubmittedParser.SurveyAnswered ans =
                new SurveySubmittedParser.SurveyAnswered("COH-ABS", SurveyDimension.COURSE, 0, true);

        // WHEN
        ingestionService.record(ans);

        // THEN
        SurveySummary saved = storedById.get(new SurveySummaryId("COH-ABS", SurveyDimension.COURSE));
        assertNotNull(saved);
        assertEquals(1, saved.getAbstentions());
        assertEquals(0, saved.getOneStar());
    }

    @Test
    @DisplayName("record with unexpected star value defaults to incrementing abstentions")
    void record_whenInvalidStars_incrementsAbstentions() {
        // GIVEN
        SurveySubmittedParser.SurveyAnswered ans =
                new SurveySubmittedParser.SurveyAnswered("COH-INV", SurveyDimension.COURSE, 99, false);

        // WHEN
        ingestionService.record(ans);

        // THEN
        SurveySummary saved = storedById.get(new SurveySummaryId("COH-INV", SurveyDimension.COURSE));
        assertNotNull(saved);
        assertEquals(1, saved.getAbstentions());
    }
}
