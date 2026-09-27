package ar.edu.utn.frc.tup.p4.administration.exceptions;

/**
 * Domain exception thrown when a requested global parameter does not exist.
 */
public class ParameterNotFoundException extends RuntimeException {

    /** Serialization version UID. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param key registry key that was not found
     */
    public ParameterNotFoundException(String key) {
        super("Parameter not found with key: " + key);
    }
}
