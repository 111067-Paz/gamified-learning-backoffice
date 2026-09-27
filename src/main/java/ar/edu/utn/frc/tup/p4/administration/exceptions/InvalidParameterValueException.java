package ar.edu.utn.frc.tup.p4.administration.exceptions;

/**
 * Excepción de dominio lanzada cuando el valor provisto para un parámetro viola las reglas de negocio o límites de rango.
 */
public class InvalidParameterValueException extends RuntimeException {

    public InvalidParameterValueException(String message) {
        super(message);
    }
}
