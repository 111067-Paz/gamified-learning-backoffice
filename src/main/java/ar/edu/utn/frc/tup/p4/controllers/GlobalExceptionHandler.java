package ar.edu.utn.frc.tup.p4.controllers;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import jakarta.validation.ConstraintViolationException;
import lombok.NoArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

/**
 * Centralized exception handler conforming to cátedra ErrorApi DTO.
 */
@RestControllerAdvice
@NoArgsConstructor
public class GlobalExceptionHandler {

    /**
     * Logger instance.
     */
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Handles validation errors from @Valid requests.
     *
     * @param ex MethodArgumentNotValidException
     * @return ResponseEntity with ErrorApi and 400 status
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorApi> handleValidationExceptions(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining("; "));
        String message = details.isBlank() ? "Error de validacion de datos" : details;
        LOG.warn("Validation error: {}", message);
        return buildErrorResponse(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * Handles constraint violation exceptions.
     *
     * @param ex ConstraintViolationException
     * @return ResponseEntity with ErrorApi and 400 status
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorApi> handleConstraintViolation(ConstraintViolationException ex) {
        LOG.warn("Constraint violation: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /**
     * Handles illegal arguments and invalid states.
     *
     * @param ex IllegalArgumentException
     * @return ResponseEntity with ErrorApi and 400 status
     */
    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<ErrorApi> handleBadRequestExceptions(RuntimeException ex) {
        LOG.warn("Bad request exception: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /**
     * Handles domain validation errors for global parameter values (US-01 CA4).
     *
     * @param ex InvalidParameterValueException
     * @return ResponseEntity with ErrorApi and 400 status
     */
    @ExceptionHandler(InvalidParameterValueException.class)
    public ResponseEntity<ErrorApi> handleInvalidParameterValue(InvalidParameterValueException ex) {
        LOG.warn("Invalid parameter value: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /**
     * Handles access denied and authorization errors.
     *
     * @param ex AccessDeniedException
     * @return ResponseEntity with ErrorApi and 403 status
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorApi> handleAccessDenied(AccessDeniedException ex) {
        LOG.warn("Access denied: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.FORBIDDEN, "Acceso denegado o permisos insuficientes");
    }

    /**
     * Handles resource not found exceptions.
     *
     * @param ex NoSuchElementException
     * @return ResponseEntity with ErrorApi and 404 status
     */
    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ErrorApi> handleNotFound(NoSuchElementException ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : "Recurso no encontrado";
        LOG.warn("Resource not found: {}", message);
        return buildErrorResponse(HttpStatus.NOT_FOUND, message);
    }

    /**
     * Handles requests for a global parameter that does not exist in the registry (US-01 CA1).
     *
     * @param ex ParameterNotFoundException
     * @return ResponseEntity with ErrorApi and 404 status
     */
    @ExceptionHandler(ParameterNotFoundException.class)
    public ResponseEntity<ErrorApi> handleParameterNotFound(ParameterNotFoundException ex) {
        LOG.warn("Parameter not found: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    /**
     * Handles Spring ResponseStatusException.
     *
     * @param ex ResponseStatusException
     * @return ResponseEntity with ErrorApi and corresponding status
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorApi> handleResponseStatusException(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        HttpStatus resolvedStatus = status != null ? status : HttpStatus.INTERNAL_SERVER_ERROR;
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        LOG.warn("Response status exception ({}): {}", resolvedStatus, message);
        return buildErrorResponse(resolvedStatus, message);
    }

    /**
     * Catch-all handler for unhandled exceptions.
     *
     * @param ex Exception
     * @return ResponseEntity with ErrorApi and 500 status
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorApi> handleGeneralException(Exception ex) {
        LOG.error("Unhandled exception caught: ", ex);
        return buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR,
                "Ha ocurrido un error interno en el servidor.");
    }

    /**
     * Constructs standard ErrorApi response.
     *
     * @param status HTTP status code
     * @param message human readable error description
     * @return ResponseEntity containing ErrorApi
     */
    private ResponseEntity<ErrorApi> buildErrorResponse(HttpStatus status, String message) {
        ErrorApi error = ErrorApi.builder()
                .timestamp(LocalDateTime.now().format(DateTimeFormatter.ISO_DATE_TIME))
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .build();
        return ResponseEntity.status(status).body(error);
    }
}
