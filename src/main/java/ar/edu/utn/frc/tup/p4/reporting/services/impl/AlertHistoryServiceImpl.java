package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertPageDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertPageQueryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertSummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.ManualAlert;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ManualAlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertHistoryService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Database pagination and counts; no complete history is loaded in memory. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AlertHistoryServiceImpl implements AlertHistoryService {
    /** Threshold alert persistence. */
    private final AlertRepository alerts;
    /** Manual alert persistence. */
    private final ManualAlertRepository manualAlerts;
    /** Applies the authenticated ADMIN scope before every query. */
    private final ReportScopeResolver scope;
    /** Shared DTO mapper. */
    private final ModelMapper mapper;

    /** {@inheritDoc} */
    @Override
    public AlertPageDto<AlertResponseDto> alerts(final AlertPageQueryDto query) {
        scope.resolve(null);
        final Sort sort = Sort.by("status").ascending().and(Sort.by("triggeredAt", "id").descending());
        final Page<Alert> page = alerts.findAll(alertFilter(query), PageRequest.of(query.getPage(), query.getSize(), sort));
        final List<AlertResponseDto> rows = page.getContent().stream().map(this::alertDto).toList();
        return new AlertPageDto<>(rows, page.getNumber(), page.getSize(), page.getTotalElements());
    }

    /** {@inheritDoc} */
    @Override
    public AlertPageDto<ManualAlertResponseDto> manual(final AlertPageQueryDto query) {
        scope.resolve(null);
        final Specification<ManualAlert> filter = (root, criteria, builder) -> query.getCourseId() == null
                ? builder.conjunction() : builder.equal(root.get("courseId"), query.getCourseId());
        final Page<ManualAlert> page = manualAlerts.findAll(filter,
                PageRequest.of(query.getPage(), query.getSize(), Sort.by("createdAt", "id").descending()));
        final List<ManualAlertResponseDto> rows = page.getContent().stream()
                .map(alert -> mapper.map(alert, ManualAlertResponseDto.class)).toList();
        return new AlertPageDto<>(rows, page.getNumber(), page.getSize(), page.getTotalElements());
    }

    /** {@inheritDoc} */
    @Override
    public AlertSummaryDto summary() {
        scope.resolve(null);
        final Specification<Alert> active = (root, query, builder) -> builder.equal(root.get("status"), AlertStatus.ACTIVE);
        return new AlertSummaryDto(alerts.count(active), manualAlerts.count());
    }

    /**
     * Maps the threshold identity without exposing a persistence proxy.
     * @param alert stored alert
     * @return HTTP response
     */
    private AlertResponseDto alertDto(final Alert alert) {
        final AlertResponseDto dto = mapper.map(alert, AlertResponseDto.class);
        if (alert.getThreshold() != null) {
            dto.setThresholdId(alert.getThreshold().getId());
        }
        return dto;
    }

    /**
     * Combines exact filters and translated search candidates in SQL.
     * @param query request filters
     * @return database predicate
     */
    private Specification<Alert> alertFilter(final AlertPageQueryDto query) {
        return (root, criteria, builder) -> {
            final List<Predicate> filters = new ArrayList<>();
            if (query.getStatus() != null) {
                filters.add(builder.equal(root.get("status"), query.getStatus()));
            }
            if (query.isPlatform()) {
                filters.add(builder.isNull(root.get("courseId")));
            } else if (query.getCourseId() != null) {
                filters.add(builder.equal(root.get("courseId"), query.getCourseId()));
            }
            if (query.getQ() != null && !query.getQ().isBlank()) {
                final String text = query.getQ().trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                final List<Predicate> matches = new ArrayList<>();
                matches.add(builder.like(builder.lower(root.get("details")), "%" + text + "%", '\\'));
                if (!query.getIndicators().isEmpty()) {
                    matches.add(root.get("indicator").in(query.getIndicators()));
                }
                if (!query.getCourses().isEmpty()) {
                    matches.add(root.get("courseId").in(query.getCourses()));
                }
                if (query.isGlobalMatch()) {
                    matches.add(builder.isNull(root.get("courseId")));
                }
                filters.add(builder.or(matches.toArray(Predicate[]::new)));
            }
            return builder.and(filters.toArray(Predicate[]::new));
        };
    }
}
