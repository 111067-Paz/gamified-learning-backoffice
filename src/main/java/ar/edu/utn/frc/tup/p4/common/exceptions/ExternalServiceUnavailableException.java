package ar.edu.utn.frc.tup.p4.common.exceptions;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a platform service the Backoffice depends on is not available
 * (HTTP 503).
 */
public class ExternalServiceUnavailableException extends BackofficeException {

    /** Serialization version of the exception. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception keeping the original failure.
     * @param message description of the unavailable dependency
     * @param cause original failure
     */
    public ExternalServiceUnavailableException(String message, Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, message, cause);
    }
}
