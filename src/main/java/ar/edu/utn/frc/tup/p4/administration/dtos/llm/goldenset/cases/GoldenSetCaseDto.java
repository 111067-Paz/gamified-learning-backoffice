package ar.edu.utn.frc.tup.p4.administration.dtos.llm.goldenset.cases;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/** Reference case of the golden set, as needed to score a review run. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GoldenSetCaseDto {

    /** Case identifier. */
    private UUID id;

    /** Unique case code, e.g. "GS-01". */
    private String code;

    /** Reference score defined by the teaching staff, between 0 and 100. */
    private BigDecimal referenceScore;

    /** Rubric dimension the case measures, e.g. "correctness". */
    private String dimension;
}
