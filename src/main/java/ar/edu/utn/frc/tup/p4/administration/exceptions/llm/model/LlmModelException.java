package ar.edu.utn.frc.tup.p4.administration.exceptions.llm.model;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import org.springframework.http.HttpStatus;

/**
 * Exception of LLM model operations or upstream communication.
 */
public class LlmModelException extends BackofficeException {

    /** Serialization version UID. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception with the given HTTP status and message.
     *
     * @param status the HTTP status code.
     * @param message the actionable error message.
     */
    public LlmModelException(HttpStatus status, String message) {
        super(status, message);
    }

    /**
     * Creates an exception with status, message and underlying cause.
     *
     * @param status the HTTP status code.
     * @param message the actionable error message.
     * @param cause the original exception cause.
     */
    public LlmModelException(HttpStatus status, String message, Throwable cause) {
        super(status, message, cause);
    }
}
