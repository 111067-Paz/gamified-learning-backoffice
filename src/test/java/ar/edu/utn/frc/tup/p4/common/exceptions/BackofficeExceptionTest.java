package ar.edu.utn.frc.tup.p4.common.exceptions;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Unit tests of the shared BackofficeException hierarchy (S3 shared contracts).
 * They also prove that the existing global handler turns every subclass into the ErrorApi
 * contract with the right status, so no slice needs its own exception handler.
 */
@DisplayName("Unit tests for the shared BackofficeException hierarchy")
class BackofficeExceptionTest {

    /** Handler under test for the ErrorApi translation; it has no dependencies. */
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("ResourceNotFoundException carries 404 and its message")
    void resourceNotFoundException_withMessage_hasNotFoundStatusAndReason() {
        // GIVEN
        String message = "Parameter PAR-99 was not found";

        // WHEN
        ResourceNotFoundException exception = new ResourceNotFoundException(message);

        // THEN
        assertEquals(HttpStatus.NOT_FOUND.value(), exception.getStatusCode().value());
        assertEquals(message, exception.getReason());
    }

    @Test
    @DisplayName("BusinessConflictException carries 409")
    void businessConflictException_withMessage_hasConflictStatus() {
        // GIVEN / WHEN
        BusinessConflictException exception = new BusinessConflictException("Model is not APPROVED");

        // THEN
        assertEquals(HttpStatus.CONFLICT.value(), exception.getStatusCode().value());
    }

    @Test
    @DisplayName("BusinessRuleViolationException carries 422")
    void businessRuleViolationException_withMessage_hasUnprocessableStatus() {
        // GIVEN / WHEN
        BusinessRuleViolationException exception =
                new BusinessRuleViolationException("No reference cases loaded");

        // THEN
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT.value(), exception.getStatusCode().value());
    }

    @Test
    @DisplayName("ExternalServiceUnavailableException carries 503 and keeps the cause")
    void externalServiceUnavailableException_withCause_hasServiceUnavailableStatusAndCause() {
        // GIVEN
        IllegalStateException cause = new IllegalStateException("T01 timeout");

        // WHEN
        ExternalServiceUnavailableException exception =
                new ExternalServiceUnavailableException("Identity service is unavailable", cause);

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE.value(), exception.getStatusCode().value());
        assertSame(cause, exception.getCause());
    }

    @Test
    @DisplayName("The global handler maps a 404 business exception to ErrorApi")
    void handleResponseStatusException_withResourceNotFound_returnsErrorApiWith404() {
        // GIVEN
        ResourceNotFoundException exception = new ResourceNotFoundException("Provider not found");

        // WHEN
        ResponseEntity<ErrorApi> response = handler.handleResponseStatusException(exception);

        // THEN
        ErrorApi body = response.getBody();
        assertNotNull(body);
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND.value(), body.getStatus());
        assertEquals(HttpStatus.NOT_FOUND.getReasonPhrase(), body.getError());
        assertEquals("Provider not found", body.getMessage());
        assertNotNull(body.getTimestamp());
    }

    @Test
    @DisplayName("The global handler maps a 409 business exception to ErrorApi")
    void handleResponseStatusException_withBusinessConflict_returnsErrorApiWith409() {
        // GIVEN
        BusinessConflictException exception = new BusinessConflictException("Duplicated provider");

        // WHEN
        ResponseEntity<ErrorApi> response = handler.handleResponseStatusException(exception);

        // THEN
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Duplicated provider", response.getBody().getMessage());
    }

    @Test
    @DisplayName("The global handler maps a 422 business exception to ErrorApi")
    void handleResponseStatusException_withBusinessRuleViolation_returnsErrorApiWith422() {
        // GIVEN
        BusinessRuleViolationException exception =
                new BusinessRuleViolationException("Results do not cover every active case");

        // WHEN
        ResponseEntity<ErrorApi> response = handler.handleResponseStatusException(exception);

        // THEN
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, response.getStatusCode());
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT.value(), response.getBody().getStatus());
    }

    @Test
    @DisplayName("The global handler maps a 503 business exception to ErrorApi")
    void handleResponseStatusException_withExternalServiceUnavailable_returnsErrorApiWith503() {
        // GIVEN
        ExternalServiceUnavailableException exception = new ExternalServiceUnavailableException(
                "Identity service is unavailable", new IllegalStateException("timeout"));

        // WHEN
        ResponseEntity<ErrorApi> response = handler.handleResponseStatusException(exception);

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("Identity service is unavailable", response.getBody().getMessage());
    }
}
