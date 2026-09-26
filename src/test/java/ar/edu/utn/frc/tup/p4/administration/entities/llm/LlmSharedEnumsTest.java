package ar.edu.utn.frc.tup.p4.administration.entities.llm;

import ar.edu.utn.frc.tup.p4.administration.entities.llm.goldenset.GoldenSetRunType;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.goldenset.GoldenSetVerdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Freezes the names of the shared LLM enums. They are a cross-slice contract: they are stored
 * as VARCHAR in the V10 tables and travel in the events, so renaming one breaks other slices.
 */
@DisplayName("Contract tests for the shared LLM enums")
class LlmSharedEnumsTest {

    @Test
    @DisplayName("LlmModelStatus keeps the lifecycle states of the plan")
    void llmModelStatus_values_matchFrozenContract() {
        // GIVEN
        List<String> expected = List.of("PENDING_REVIEW", "APPROVED", "REJECTED", "ACTIVE", "RESERVE", "RETIRED");

        // WHEN
        List<String> actual = Arrays.stream(LlmModelStatus.values()).map(Enum::name).toList();

        // THEN
        assertEquals(expected, actual);
    }

    @Test
    @DisplayName("LlmFunction keeps the four platform functions")
    void llmFunction_values_matchFrozenContract() {
        // GIVEN
        List<String> expected = List.of("TUTOR", "EVALUATOR", "GENERATOR", "MODERATOR");

        // WHEN
        List<String> actual = Arrays.stream(LlmFunction.values()).map(Enum::name).toList();

        // THEN
        assertEquals(expected, actual);
    }

    @Test
    @DisplayName("GoldenSetRunType keeps the candidate and periodic run types")
    void goldenSetRunType_values_matchFrozenContract() {
        // GIVEN
        List<String> expected = List.of("CANDIDATE_REVIEW", "PERIODIC_DRIFT");

        // WHEN
        List<String> actual = Arrays.stream(GoldenSetRunType.values()).map(Enum::name).toList();

        // THEN
        assertEquals(expected, actual);
    }

    @Test
    @DisplayName("GoldenSetVerdict keeps the five review outcomes")
    void goldenSetVerdict_values_matchFrozenContract() {
        // GIVEN
        List<String> expected = List.of(
                "APPROVED", "REJECTED", "WITHIN_TOLERANCE", "DRIFT_DETECTED", "DRIFT_DETECTED_NO_FALLBACK");

        // WHEN
        List<String> actual = Arrays.stream(GoldenSetVerdict.values()).map(Enum::name).toList();

        // THEN
        assertEquals(expected, actual);
    }
}
