package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import org.springframework.http.HttpStatus;

/**
 * Thrown when a dynamic report definition (US-15) breaks the allow-list
 * rules of the engine (HTTP 400).
 */
public class InvalidReportDefinitionException extends BackofficeException {

    /** Serialization version of the exception. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception with a clear message for the client.
     * @param message description of the problem
     */
    public InvalidReportDefinitionException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
