package ar.edu.utn.frc.tup.p4.common.exceptions;

import org.springframework.http.HttpStatus;

/**
 * Thrown when the request conflicts with the current state of a resource (HTTP
 * 409).
 */
public class BusinessConflictException extends BackofficeException {

    /** Serialization version of the exception. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception with a clear message for the client.
     * @param message description of the problem
     */
    public BusinessConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }

    /**
     * Creates the exception with a clear message and root cause.
     * @param message description of the problem
     * @param cause original failure
     */
    public BusinessConflictException(String message, Throwable cause) {
        super(HttpStatus.CONFLICT, message, cause);
    }
}

