package ar.edu.utn.frc.tup.p4.administration.exceptions;

/**
 * Domain exception thrown when a parameter value breaks its business rules
 * or range limits.
 */
public class InvalidParameterValueException extends RuntimeException {

    /** Serialization version UID. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message rule the value breaks
     */
    public InvalidParameterValueException(String message) {
        super(message);
    }
}
