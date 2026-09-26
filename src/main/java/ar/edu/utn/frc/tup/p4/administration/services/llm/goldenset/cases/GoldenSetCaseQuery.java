package ar.edu.utn.frc.tup.p4.administration.services.llm.goldenset.cases;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.goldenset.cases.GoldenSetCaseDto;

import java.util.List;

/**
 * Read port over the golden set cases (implemented by S8, frozen contract).
 * Consumer: S6, to score review runs over every active case.
 */
public interface GoldenSetCaseQuery {

    /**
     * Lists the active reference cases.
     * @return the active cases, or an empty list when none is loaded
     */
    List<GoldenSetCaseDto> findActiveCases();
}
