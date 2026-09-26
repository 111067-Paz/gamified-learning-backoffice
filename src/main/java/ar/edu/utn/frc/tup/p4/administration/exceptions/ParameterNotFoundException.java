package ar.edu.utn.frc.tup.p4.administration.exceptions;

/**
 * Excepción de dominio lanzada cuando se intenta consultar o actualizar un parámetro inexistente.
 */
public class ParameterNotFoundException extends RuntimeException {

    public ParameterNotFoundException(String key) {
        super("Parámetro no encontrado con la clave: " + key);
    }
}
