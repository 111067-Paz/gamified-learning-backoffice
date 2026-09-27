package ar.edu.utn.frc.tup.p4.common.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Base business exception shared by every slice of the Backoffice. It extends
 * {@link ResponseStatusException}, so the existing global handler already turns
 * it into the ErrorApi contract with the right HTTP status, without per-slice
 * handlers.
 */
public class BackofficeException extends ResponseStatusException {

    /** Serialization version of the exception. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates a business exception with the given status and message.
     * @param status HTTP status that describes what went wrong
     * @param message clear and actionable description for the client
     */
    public BackofficeException(HttpStatus status, String message) {
        super(status, message);
    }

    /**
     * Creates a business exception that keeps the original cause.
     * @param status HTTP status that describes what went wrong
     * @param message clear and actionable description for the client
     * @param cause original failure
     */
    public BackofficeException(HttpStatus status, String message, Throwable cause) {
        super(status, message, cause);
    }
}
