package ar.edu.utn.frc.tup.p4.controllers;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import jakarta.validation.ConstraintViolationException;
import lombok.NoArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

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
                .map(this::describeFieldError)
                .collect(Collectors.joining("; "));
        String message = details.isBlank() ? "Request validation failed" : details;
        LOG.warn("Validation error: {}", message);
        return buildErrorResponse(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * Handles a missing or unconvertible header, parameter or request body.
     *
     * @param ex binding failure raised before the controller method runs
     * @return ResponseEntity with ErrorApi and 400 status
     */
    @ExceptionHandler({MissingRequestHeaderException.class, MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ErrorApi> handleRequestBindingException(Exception ex) {
        // Without this handler the catch-all answers 500 to a client mistake.
        // The message names the header or parameter but never echoes its value.
        String message = switch (ex) {
            case MissingRequestHeaderException header ->
                    "Missing required header " + header.getHeaderName();
            case MissingServletRequestParameterException parameter ->
                    "Missing required parameter " + parameter.getParameterName();
            case MethodArgumentTypeMismatchException mismatch ->
                    "Parameter " + mismatch.getName() + " has an invalid format";
            default -> "The request body is missing or malformed";
        };
        LOG.warn("Request binding error: {}", message);
        return buildErrorResponse(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * Maps HTTP protocol errors (404, 405 and 415) to ErrorApi.
     *
     * @param ex protocol error raised by Spring MVC before any controller runs
     * @return ResponseEntity with ErrorApi, the protocol status and its headers
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class,
            HttpRequestMethodNotSupportedException.class, HttpMediaTypeNotSupportedException.class})
    public ResponseEntity<ErrorApi> handleProtocolException(Exception ex) {
        // These are client mistakes: without this handler the catch-all
        // answered 500 and inflated the server failure metrics. The headers
        // keep what the protocol requires, such as Allow on a 405.
        HttpStatus status = HttpStatus.NOT_FOUND;
        HttpHeaders headers = HttpHeaders.EMPTY;
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatus resolved = HttpStatus.resolve(errorResponse.getStatusCode().value());
            status = resolved != null ? resolved : HttpStatus.BAD_REQUEST;
            headers = errorResponse.getHeaders();
        }
        String message = "Resource not found";
        if (ex instanceof HttpRequestMethodNotSupportedException method) {
            message = "HTTP method " + method.getMethod() + " is not supported by this resource";
        } else if (ex instanceof HttpMediaTypeNotSupportedException) {
            message = "Content type is not supported";
        }
        LOG.warn("HTTP protocol error ({}): {}", status.value(), message);
        return ResponseEntity.status(status).headers(headers).body(buildErrorApi(status, message));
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
     * Handles illegal arguments (client mistakes). IllegalStateException is
     * left to the catch-all so internal state failures answer 500, not 400.
     *
     * @param ex IllegalArgumentException
     * @return ResponseEntity with ErrorApi and 400 status
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorApi> handleBadRequestExceptions(IllegalArgumentException ex) {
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
        return buildErrorResponse(HttpStatus.FORBIDDEN, "Access denied: insufficient permissions");
    }

    /**
     * Handles resource not found exceptions.
     *
     * @param ex NoSuchElementException
     * @return ResponseEntity with ErrorApi and 404 status
     */
    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ErrorApi> handleNotFound(NoSuchElementException ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : "Resource not found";
        LOG.warn("Resource not found: {}", message);
        return buildErrorResponse(HttpStatus.NOT_FOUND, message);
    }

    /**
     * Handles a global parameter missing from the registry (US-01 CA1).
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
     * Maps any BackofficeException subclass to ErrorApi with its own status.
     *
     * @param ex BackofficeException thrown by any slice
     * @return ResponseEntity with ErrorApi and the exception status
     */
    @ExceptionHandler(BackofficeException.class)
    public ResponseEntity<ErrorApi> handleBackofficeException(BackofficeException ex) {
        // More specific than ResponseStatusException, so Spring picks this one
        // for every slice exception; the reason is written for the client.
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        HttpStatus resolvedStatus = status != null ? status : HttpStatus.INTERNAL_SERVER_ERROR;
        String message = ex.getReason() != null ? ex.getReason() : resolvedStatus.getReasonPhrase();
        if (resolvedStatus.is5xxServerError()) {
            LOG.error("Backoffice exception ({}): {}", resolvedStatus.value(), message, ex);
        } else {
            LOG.warn("Backoffice exception ({}): {}", resolvedStatus.value(), message);
        }
        return buildErrorResponse(resolvedStatus, message);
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
        // getMessage() also carries the nested cause, so it never reaches the client.
        String message = ex.getReason() != null ? ex.getReason() : resolvedStatus.getReasonPhrase();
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
        return buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "An internal server error occurred");
    }

    /**
     * Describes a field error without Spring's technical conversion text.
     *
     * @param fieldError validation or binding error of one field
     * @return message safe to return to the client
     */
    private String describeFieldError(FieldError fieldError) {
        if (fieldError.isBindingFailure()) {
            return "Parameter " + fieldError.getField() + " has an invalid format";
        }
        return fieldError.getDefaultMessage();
    }

    /**
     * Constructs standard ErrorApi response.
     *
     * @param status HTTP status code
     * @param message human readable error description
     * @return ResponseEntity containing ErrorApi
     */
    private ResponseEntity<ErrorApi> buildErrorResponse(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(buildErrorApi(status, message));
    }

    /**
     * Builds the ErrorApi body shared by every handler.
     *
     * @param status HTTP status code
     * @param message human readable error description
     * @return ErrorApi with timestamp, status, error and message
     */
    private ErrorApi buildErrorApi(HttpStatus status, String message) {
        return ErrorApi.builder()
                .timestamp(LocalDateTime.now().format(DateTimeFormatter.ISO_DATE_TIME))
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .build();
    }
}
