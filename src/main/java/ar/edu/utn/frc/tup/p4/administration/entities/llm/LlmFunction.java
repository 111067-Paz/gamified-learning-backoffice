package ar.edu.utn.frc.tup.p4.administration.entities.llm;

/**
 * Platform function an LLM model is assigned to. Each function has a single
 * active model.
 */
public enum LlmFunction {

    /** Pedagogical AI tutor that guides the student. */
    TUTOR,

    /**
     * Automatic evaluator of submissions (calibrated against the golden set).
     */
    EVALUATOR,

    /** Generator of personalized challenges. */
    GENERATOR,

    /** Moderator of user generated content. */
    MODERATOR
}
