package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportDimension;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Anonymity guard of the survey metrics in the dynamic report engine
 * (US-15, 15-T5). Survey answers may only be shown aggregated, with at least
 * PAR-18 answers and once the survey closed (D-07, RF-ENC-13). The engine has
 * no survey strategy, so today those metrics are never computed. These tests
 * fail the day that changes, so whoever enables them also applies PAR-18.
 */
@Tag("unit")
@DisplayName("Survey metrics stay out of the engine until PAR-18 is applied to them (15-T5)")
class SurveyMetricsAnonymityGuardTest {

    /** The survey metrics of the allow-list; a new one must be added here on purpose. */
    private static final Set<ReportMetric> SURVEY_METRICS = EnumSet.of(ReportMetric.CSAT_SATISFIED_PCT,
            ReportMetric.CSAT_DETRACTOR_PCT, ReportMetric.SURVEY_RESPONSES, ReportMetric.SURVEY_ABSTENTIONS);

    /** What the failure tells whoever enables a survey strategy. */
    private static final String ENABLING_SURVEYS = "A survey metric became executable. Before enabling it, "
            + "apply PAR-18 (MinimumSampleProvider) and the closed survey rule with CsatKpiCalculator, "
            + "test both in the engine and then update this guard.";

    @Test
    @DisplayName("The survey family holds exactly the four survey metrics, all from the courses theme (T02)")
    void ruleOf_surveyFamily_isExactlyTheSurveyMetrics() {
        // GIVEN
        ReportMetric[] metrics = ReportMetric.values();

        // WHEN
        Set<ReportMetric> surveyFamily = Arrays.stream(metrics)
                .filter(metric -> MetricRules.ruleOf(metric).family() == MetricRules.Family.SURVEY)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(ReportMetric.class)));

        // THEN: a survey metric filed under another family would skip this guard
        assertEquals(SURVEY_METRICS, surveyFamily);
        surveyFamily.forEach(metric -> assertEquals("T02", MetricRules.ruleOf(metric).sourceTeam(), metric::name));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = ReportMetric.class,
            names = {"CSAT_SATISFIED_PCT", "CSAT_DETRACTOR_PCT", "SURVEY_RESPONSES", "SURVEY_ABSTENTIONS"})
    @DisplayName("No survey metric is executable while the engine does not apply PAR-18")
    void ruleOf_surveyMetric_isNotExecutable(ReportMetric metric) {
        // GIVEN
        MetricRules.Rule rule = MetricRules.ruleOf(metric);

        // WHEN
        boolean executable = rule.executable();

        // THEN
        assertFalse(executable, ENABLING_SURVEYS);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = ReportMetric.class,
            names = {"CSAT_SATISFIED_PCT", "CSAT_DETRACTOR_PCT", "SURVEY_RESPONSES", "SURVEY_ABSTENTIONS"})
    @DisplayName("A survey metric is only grouped by course: never by week, challenge or risk level")
    void ruleOf_surveyMetric_isGroupedOnlyByCourse(ReportMetric metric) {
        // GIVEN
        MetricRules.Rule rule = MetricRules.ruleOf(metric);

        // WHEN
        Set<ReportDimension> allowed = rule.allowedDimensions();

        // THEN: a smaller group would cross the answers with subgroups of students
        assertEquals(EnumSet.of(ReportDimension.COURSE), allowed);
    }
}
