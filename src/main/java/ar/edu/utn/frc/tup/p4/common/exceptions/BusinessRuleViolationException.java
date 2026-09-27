package ar.edu.utn.frc.tup.p4.common.exceptions;

import org.springframework.http.HttpStatus;

/** Thrown when a well-formed request breaks a business rule (HTTP 422). */
public class BusinessRuleViolationException extends BackofficeException {

    /** Serialization version of the exception. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception with a clear message for the client.
     * @param message description of the problem
     */
    public BusinessRuleViolationException(String message) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
