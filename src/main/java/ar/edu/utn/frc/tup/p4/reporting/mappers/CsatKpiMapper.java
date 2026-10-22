package ar.edu.utn.frc.tup.p4.reporting.mappers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.freshness.DataFreshnessDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.kpi.CsatKpiDto;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.CsatKpiResult;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.KpiStatus;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mapper component that turns the CSAT calculation into the DTO of S2-00
 * (HU13). The status travels by name and as the two flags of S2-00. It is
 * written by hand because the source is an immutable record and the
 * distribution changes from a list to a map keyed by star.
 */
@Component
@NoArgsConstructor
public class CsatKpiMapper {

    // A hidden value stays null, abstentions included: the DTO field is boxed
    // for that, because even a zero would tell a viewer something.
    /**
     * Maps one calculation result to the DTO.
     * @param courseId course the KPIs belong to
     * @param result the calculation result
     * @param freshness freshness of the data behind the report
     * @return the DTO
     */
    public CsatKpiDto toDto(String courseId, CsatKpiResult result, DataFreshnessDto freshness) {
        return CsatKpiDto.builder()
                .courseId(courseId)
                .status(result.status().name())
                .distribution(distributionByStar(result.distribution()))
                .responses(result.responses())
                .abstentions(result.abstentions() == null ? null : Long.valueOf(result.abstentions()))
                .satisfiedPct(result.satisfactionPercent())
                .detractorPct(result.detractorsPercent())
                .insufficientSample(result.status() == KpiStatus.INSUFFICIENT_SAMPLE)
                .availableAfterCourseClose(result.status() == KpiStatus.AVAILABLE_AFTER_COURSE_CLOSE)
                .freshness(freshness)
                .build();
    }

    /**
     * Keys the counts by star, from 1 to 5 in order.
     *
     * @param counts answers from 1 to 5 stars, or empty while hidden
     * @return the answers per star, empty while hidden
     */
    private static Map<Integer, Long> distributionByStar(List<Integer> counts) {
        Map<Integer, Long> distribution = new LinkedHashMap<>();
        for (int index = 0; index < counts.size(); index++) {
            distribution.put(index + 1, counts.get(index).longValue());
        }
        return distribution;
    }
}
