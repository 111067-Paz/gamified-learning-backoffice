package ar.edu.utn.frc.tup.p4.administration.exceptions;

import org.springframework.http.HttpStatusCode;
import org.springframework.web.server.ResponseStatusException;

import java.io.Serial;

/**
 * Falla al consumir el servicio de identidad del Tema 01.
 * Extiende ResponseStatusException para que el manejador global ya
 * existente la traduzca al DTO ErrorApi conservando el estado HTTP,
 * sin necesidad de registrar un handler adicional.
 */
public class IdentityServiceException extends ResponseStatusException {

    /** Version de serializacion de la excepcion. */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Crea la excepcion conservando la causa original.
     * @param status estado HTTP a propagar al cliente
     * @param reason descripcion legible del fallo
     * @param cause error original del transporte o del upstream
     */
    public IdentityServiceException(HttpStatusCode status, String reason, Throwable cause) {
        super(status, reason, cause);
    }
}
