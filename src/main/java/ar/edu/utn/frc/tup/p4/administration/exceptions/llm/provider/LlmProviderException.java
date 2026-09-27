package ar.edu.utn.frc.tup.p4.administration.exceptions.llm.provider;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when an error occurs during LLM provider operations or upstream communication.
 */
public class LlmProviderException extends BackofficeException {

    /**
     * Serialization version UID.
     */
    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception with the given HTTP status and message.
     *
     * @param status  HTTP status code
     * @param message actionable error message
     */
    public LlmProviderException(HttpStatus status, String message) {
        super(status, message);
    }

    /**
     * Creates an exception with status, message and underlying cause.
     *
     * @param status  HTTP status code
     * @param message actionable error message
     * @param cause   original exception cause
     */
    public LlmProviderException(HttpStatus status, String message, Throwable cause) {
        super(status, message, cause);
    }
}
