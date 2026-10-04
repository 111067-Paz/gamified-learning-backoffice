package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportConfigDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRowDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRunRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRunResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.freshness.DataFreshnessDto;
import ar.edu.utn.frc.tup.p4.reporting.services.DataFreshnessProvider;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.ReportMetricAvailability;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.ReportRunService;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.ReportTemplateLookup;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.InvalidReportDefinitionException;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.MetricRules;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportDefinitionValidator;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportPeriodResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportPlan;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportScopeGuard;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ScopedReportRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

// Not transactional on purpose: the definition is judged before a
// connection is taken, only the runner opens the read-only transaction and
// the freshness is asked after it (a missing PAR must not roll it back).
/**
 * Runs a dynamic report (US-15): resolves its definition, validates it,
 * executes what the engine can compute and pages the result.
 */
@Service
@RequiredArgsConstructor
public class ReportRunServiceImpl implements ReportRunService {

    /** Checks the definition against the allow-list (400). */
    private final ReportDefinitionValidator validator;

    /** Fills and limits the period of the report (400 and 422). */
    private final ReportPeriodResolver periodResolver;

    /** Gives the id of the caller, the owner of the templates it runs. */
    private final ReportScopeGuard scopeGuard;

    /** Resolves the scope (403) and reads inside one transaction. */
    private final ScopedReportRunner runner;

    /** Freshness of the sources behind the report (HU10). */
    private final DataFreshnessProvider freshnessProvider;

    /** Template store, when the context has one (15-T3). */
    private final ObjectProvider<ReportTemplateLookup> templateLookups;

    /** Metric catalog, when the context has one (15-T1). */
    private final ObjectProvider<ReportMetricAvailability> availabilities;

    /**
     * Definition ready to run.
     *
     * @param config normalized definition that passed every rule
     * @param period period resolved against defaults and limits
     */
    private record Definition(ReportConfigDto config, ReportPlan.Period period) {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ReportRunResponseDto run(ReportRunRequestDto request) {
        Definition definition = definitionOf(request);
        ReportConfigDto config = definition.config();
        List<ReportMetric> executable = config.getMetrics().stream().filter(this::isExecutable).toList();
        List<ReportMetric> unavailable = config.getMetrics().stream()
                .filter(metric -> !executable.contains(metric)).toList();
        ReportPlan plan = new ReportPlan(executable, config.getGroupBy(), config.getRiskLevels(),
                definition.period());
        // Always called, even with nothing to execute: the 403 comes first.
        List<ReportRowDto> rows = runner.run(plan, config.getCourseId());
        DataFreshnessDto freshness = freshnessProvider.freshnessOf(
                sourceTeamsOf(executable.isEmpty() ? config.getMetrics() : executable));
        return ReportRunResponseDto.builder()
                .metrics(executable)
                .groupBy(config.getGroupBy())
                .rows(pageOf(rows, request.getPage(), request.getSize()))
                .unavailableMetrics(unavailable)
                .page(request.getPage())
                .size(request.getSize())
                .totalElements(rows.size())
                .freshness(freshness)
                .build();
    }

    // The request rule is checked again: the service may be called directly.
    private Definition definitionOf(ReportRunRequestDto request) {
        Long templateId = request.getTemplateId();
        ReportConfigDto inline = request.getConfig();
        if ((templateId == null) == (inline == null)) {
            throw new InvalidReportDefinitionException("Exactly one of templateId or config is required");
        }
        if (inline != null) {
            return validated(inline);
        }
        ReportConfigDto saved = savedConfigOf(templateId);
        try {
            return validated(saved);
        } catch (InvalidReportDefinitionException invalid) {
            // The caller sent a valid request; what broke is the stored state.
            throw new BackofficeException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "The saved template is no longer a valid report: " + invalid.getReason(), invalid);
        }
    }

    private Definition validated(ReportConfigDto config) {
        ReportConfigDto normalized = validator.validate(config);
        return new Definition(normalized, periodResolver.resolve(normalized.getFrom(), normalized.getTo()));
    }

    // A missing template and one of another owner answer the same 404.
    private ReportConfigDto savedConfigOf(long templateId) {
        ReportTemplateLookup lookup = templateLookups.getIfAvailable();
        if (lookup == null) {
            throw new ResourceNotFoundException(
                    "Report templates are not available yet: send the report as an inline config");
        }
        return lookup.findOwnedConfig(templateId, scopeGuard.callerId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Report template %d was not found".formatted(templateId)));
    }

    // Executable only when the engine can compute it and the catalog, if
    // there is one, offers it; the catalog alone never enables a metric.
    private boolean isExecutable(ReportMetric metric) {
        ReportMetricAvailability availability = availabilities.getIfAvailable();
        return MetricRules.ruleOf(metric).executable()
                && (availability == null || availability.isAvailable(metric));
    }

    private static List<String> sourceTeamsOf(List<ReportMetric> metrics) {
        return metrics.stream().map(metric -> MetricRules.ruleOf(metric).sourceTeam()).distinct().toList();
    }

    // A page past the end is empty; the total still tells the real size.
    private static List<ReportRowDto> pageOf(List<ReportRowDto> rows, int page, int size) {
        long first = (long) page * size;
        if (first >= rows.size()) {
            return List.of();
        }
        long last = Math.min(first + size, rows.size());
        return List.copyOf(rows.subList((int) first, (int) last));
    }
}
