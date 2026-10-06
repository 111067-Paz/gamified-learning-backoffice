package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.MetricAvailability;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetricInfoDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.contracts.ContractStatus;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.ReportMetricCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the coherence between the two tables of US-15: the rules of the
 * engine (what it can compute) and the catalog (what is offered to the
 * user). Every difference below is accepted and written down; a new one
 * fails here, so the two owners have to agree on it before it ships.
 */
@Tag("unit")
class MetricRulesCatalogCoherenceTest {

    /** Themes a metric of the allow-list may depend on. */
    private static final List<String> SOURCE_TEAMS = List.of("T02", "T03", "T05", "T10");

    /**
     * Accepted: the catalog can offer these once their contract is agreed,
     * but the engine has no strategy for their family yet. A run answers
     * them in unavailableMetrics, never with a value.
     */
    private static final Set<ReportMetric> OFFERED_BEFORE_THE_ENGINE_COMPUTES_THEM = EnumSet.of(
            ReportMetric.CSAT_SATISFIED_PCT, ReportMetric.CSAT_DETRACTOR_PCT, ReportMetric.SURVEY_RESPONSES,
            ReportMetric.SURVEY_ABSTENTIONS, ReportMetric.PROMOTION_RATE, ReportMetric.DROPOUT_RATE,
            ReportMetric.LATE_SUBMISSIONS);

    /**
     * Accepted: the catalog names who signs the contract (T12, our own read
     * model, needs none); the engine names whose events keep the data fresh
     * (T03 feeds the risk read model), which is what HU10 must report.
     */
    private static final Map<ReportMetric, List<String>> SOURCE_TEAM_DIFFERENCES =
            Map.of(ReportMetric.RISK_DISTRIBUTION, List.of("T03", "T12"));

    private static Map<String, ContractStatus> contracts(ContractStatus status) {
        return SOURCE_TEAMS.stream().collect(Collectors.toMap(Function.identity(), team -> status));
    }

    private static Map<ReportMetric, ReportMetricInfoDto> catalog(Map<String, ContractStatus> contracts) {
        Map<ReportMetric, ReportMetricInfoDto> entries = new EnumMap<>(ReportMetric.class);
        ReportMetricCatalog.describeAll(contracts).forEach(info -> entries.put(info.getMetric(), info));
        return entries;
    }

    private static Set<ReportMetric> offered(Map<String, ContractStatus> contracts) {
        return catalog(contracts).values().stream()
                .filter(info -> info.getAvailability() == MetricAvailability.AVAILABLE)
                .map(ReportMetricInfoDto::getMetric)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(ReportMetric.class)));
    }

    private static Set<ReportMetric> executable() {
        return Arrays.stream(ReportMetric.values())
                .filter(metric -> MetricRules.ruleOf(metric).executable())
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(ReportMetric.class)));
    }

    @Test
    @DisplayName("source team - both tables name the same theme, but for the documented difference")
    void sourceTeam_everyMetric_matchesButForTheDocumentedDifference() {
        // GIVEN
        Map<ReportMetric, ReportMetricInfoDto> entries = catalog(Map.of());
        Map<ReportMetric, List<String>> differences = new EnumMap<>(ReportMetric.class);

        // WHEN
        for (ReportMetric metric : ReportMetric.values()) {
            String engineTeam = MetricRules.ruleOf(metric).sourceTeam();
            String catalogTeam = entries.get(metric).getSourceTeam();
            if (!engineTeam.equals(catalogTeam)) {
                differences.put(metric, List.of(engineTeam, catalogTeam));
            }
        }

        // THEN
        assertEquals(SOURCE_TEAM_DIFFERENCES, differences);
    }

    @Test
    @DisplayName("every contract agreed - what the catalog offers and the engine cannot compute is the known list")
    void availability_everyContractAgreed_differsOnlyInTheFamiliesWithoutStrategy() {
        // GIVEN
        Set<ReportMetric> offered = offered(contracts(ContractStatus.AGREED));
        Set<ReportMetric> executable = executable();

        // WHEN
        Set<ReportMetric> offeredOnly = EnumSet.copyOf(offered);
        offeredOnly.removeAll(executable);

        // THEN: and the catalog never hides for good a metric the engine computes
        assertEquals(OFFERED_BEFORE_THE_ENGINE_COMPUTES_THEM, offeredOnly);
        assertTrue(offered.containsAll(executable));
    }

    @Test
    @DisplayName("no contract agreed - the catalog only offers our own data, and the engine computes it")
    void availability_noContractAgreed_offersOnlyWhatTheEngineComputesFromOwnData() {
        // GIVEN
        Map<String, ContractStatus> contracts = contracts(ContractStatus.IN_PROGRESS);

        // WHEN
        Set<ReportMetric> offered = offered(contracts);

        // THEN
        assertEquals(EnumSet.of(ReportMetric.RISK_DISTRIBUTION), offered);
        assertTrue(executable().containsAll(offered));
    }

    @Test
    @DisplayName("only T03 agreed, as in the seed - the catalog offers exactly what the engine computes")
    void availability_onlyChallengesAgreed_matchesTheEngineExactly() {
        // GIVEN: V14 seeds T03 as AGREED; T02, T05 and T10 are still open
        Map<String, ContractStatus> contracts = Map.of("T03", ContractStatus.AGREED);

        // WHEN
        Set<ReportMetric> offered = offered(contracts);

        // THEN
        assertEquals(executable(), offered);
    }

    @Test
    @DisplayName("a metric the source does not provide is never available in the engine either")
    void availability_notProvidedByTheSource_isNotAvailableInTheEngine() {
        // GIVEN
        Map<ReportMetric, ReportMetricInfoDto> entries = catalog(contracts(ContractStatus.AGREED));

        // WHEN
        List<ReportMetric> notProvided = entries.values().stream()
                .filter(info -> info.getAvailability() == MetricAvailability.NOT_PROVIDED)
                .map(ReportMetricInfoDto::getMetric).toList();

        // THEN
        assertEquals(List.of(ReportMetric.AI_TUTOR_USAGE), notProvided);
        assertTrue(notProvided.stream().noneMatch(metric -> MetricRules.ruleOf(metric).available()));
    }
}
