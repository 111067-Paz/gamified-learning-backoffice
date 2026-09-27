package ar.edu.utn.frc.tup.p4.administration.exceptions;

/**
 * Domain exception thrown when a requested global parameter does not exist.
 */
public class ParameterNotFoundException extends RuntimeException {

    public ParameterNotFoundException(String key) {
        super("Parameter not found with key: " + key);
    }
}
