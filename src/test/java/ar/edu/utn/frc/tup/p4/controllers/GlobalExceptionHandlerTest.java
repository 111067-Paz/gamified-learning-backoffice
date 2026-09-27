package ar.edu.utn.frc.tup.p4.controllers;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ExternalServiceUnavailableException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for GlobalExceptionHandler.
 */
public class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
    }

    /**
     * Test validation exception handling with field errors.
     */
    @Test
    @DisplayName("handleValidationExceptions returns 400 with concatenated messages")
    public void handleValidationExceptions_conErroresDeCampo_retornaBadRequest() {
        // GIVEN
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        FieldError fieldError = new FieldError("objectName", "key", "El campo key es obligatorio");

        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError));

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleValidationExceptions(ex);

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Bad Request", response.getBody().getError());
        assertEquals("El campo key es obligatorio", response.getBody().getMessage());
        assertNotNull(response.getBody().getTimestamp());
    }

    /**
     * Test validation exception handling without field errors.
     */
    @Test
    @DisplayName("handleValidationExceptions returns 400 with default message when field errors empty")
    public void handleValidationExceptions_sinErroresDeCampo_retornaBadRequestConMensajePorDefecto() {
        // GIVEN
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);

        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors()).thenReturn(Collections.emptyList());

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleValidationExceptions(ex);

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Error de validacion de datos", response.getBody().getMessage());
    }

    /**
     * Test constraint violation exception.
     */
    @Test
    @DisplayName("handleConstraintViolation returns 400 with violation message")
    public void handleConstraintViolation_violacionDeRestriccion_retornaBadRequest() {
        // GIVEN
        ConstraintViolationException ex = new ConstraintViolationException("Valor fuera de rango permitido", null);

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleConstraintViolation(ex);

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Valor fuera de rango permitido", response.getBody().getMessage());
    }

    /**
     * Test illegal argument exception.
     */
    @Test
    @DisplayName("handleBadRequestExceptions returns 400 with exception message")
    public void handleBadRequestExceptions_argumentoIlegal_retornaBadRequest() {
        // GIVEN
        IllegalArgumentException ex = new IllegalArgumentException("Parametro no reconocido: PAR-99");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleBadRequestExceptions(ex);

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Parametro no reconocido: PAR-99", response.getBody().getMessage());
    }

    /**
     * Test access denied exception.
     */
    @Test
    @DisplayName("handleAccessDenied returns 403 Forbidden with friendly message")
    public void handleAccessDenied_permisosInsuficientes_retornaForbidden() {
        // GIVEN
        AccessDeniedException ex = new AccessDeniedException("Access is denied");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleAccessDenied(ex);

        // THEN
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(403, response.getBody().getStatus());
        assertEquals("Forbidden", response.getBody().getError());
        assertEquals("Acceso denegado o permisos insuficientes", response.getBody().getMessage());
    }

    /**
     * Test resource not found exception.
     */
    @Test
    @DisplayName("handleNotFound returns 404 Not Found")
    public void handleNotFound_elementoInexistente_retornaNotFound() {
        // GIVEN
        NoSuchElementException ex = new NoSuchElementException("Parametro PAR-01 no encontrado");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleNotFound(ex);

        // THEN
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(404, response.getBody().getStatus());
        assertEquals("Not Found", response.getBody().getError());
        assertEquals("Parametro PAR-01 no encontrado", response.getBody().getMessage());
    }

    /**
     * Test parameter not found domain exception (US-01 CA1).
     */
    @Test
    @DisplayName("handleParameterNotFound returns 404 Not Found")
    public void handleParameterNotFound_claveInexistente_retornaNotFound() {
        // GIVEN
        ParameterNotFoundException ex = new ParameterNotFoundException("PAR-99");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleParameterNotFound(ex);

        // THEN
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(404, response.getBody().getStatus());
        assertEquals("Not Found", response.getBody().getError());
        // The handler forwards the domain message as is; its wording belongs to S1.
        assertEquals(ex.getMessage(), response.getBody().getMessage());
        assertTrue(response.getBody().getMessage().contains("PAR-99"));
    }

    /**
     * Test invalid parameter value domain exception (US-01 CA4).
     */
    @Test
    @DisplayName("handleInvalidParameterValue returns 400 Bad Request")
    public void handleInvalidParameterValue_valorFueraDeRango_retornaBadRequest() {
        // GIVEN
        InvalidParameterValueException ex =
                new InvalidParameterValueException("El valor para PAR-04 debe ser un porcentaje entre 0 y 100");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleInvalidParameterValue(ex);

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Bad Request", response.getBody().getError());
        assertEquals("El valor para PAR-04 debe ser un porcentaje entre 0 y 100", response.getBody().getMessage());
    }

    /**
     * Test response status exception.
     */
    @Test
    @DisplayName("handleResponseStatusException returns configured status and reason")
    public void handleResponseStatusException_statusPersonalizado_retornaStatusYRason() {
        // GIVEN
        ResponseStatusException ex = new ResponseStatusException(HttpStatus.CONFLICT, "Conflicto de version de parametro");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleResponseStatusException(ex);

        // THEN
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(409, response.getBody().getStatus());
        assertEquals("Conflict", response.getBody().getError());
        assertEquals("Conflicto de version de parametro", response.getBody().getMessage());
    }

    /**
     * Test general unhandled exception.
     */
    @Test
    @DisplayName("handleGeneralException returns 500 without leaking stack trace")
    public void handleGeneralException_errorInesperado_retornaInternalServerErrorSeguro() {
        // GIVEN
        NullPointerException ex = new NullPointerException("Null reference inside service");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleGeneralException(ex);

        // THEN
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(500, response.getBody().getStatus());
        assertEquals("Internal Server Error", response.getBody().getError());
        assertEquals("Ha ocurrido un error interno en el servidor.", response.getBody().getMessage());
    }

    @Test
    @DisplayName("handleBackofficeException maps ResourceNotFoundException to 404 with its reason")
    public void handleBackofficeException_resourceNotFound_returns404WithReason() {
        // GIVEN
        ResourceNotFoundException ex = new ResourceNotFoundException("No existe el recurso pedido");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleBackofficeException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.NOT_FOUND, "No existe el recurso pedido");
    }

    @Test
    @DisplayName("handleBackofficeException maps BusinessConflictException to 409 with its reason")
    public void handleBackofficeException_businessConflict_returns409WithReason() {
        // GIVEN
        BusinessConflictException ex = new BusinessConflictException("El recurso ya existe");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleBackofficeException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.CONFLICT, "El recurso ya existe");
    }

    @Test
    @DisplayName("handleBackofficeException maps BusinessRuleViolationException to 422 with its reason")
    public void handleBackofficeException_businessRuleViolation_returns422WithReason() {
        // GIVEN
        BusinessRuleViolationException ex = new BusinessRuleViolationException("La regla de negocio no se cumple");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleBackofficeException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.UNPROCESSABLE_CONTENT, "La regla de negocio no se cumple");
    }

    @Test
    @DisplayName("handleBackofficeException maps ExternalServiceUnavailableException to 503 without the cause")
    public void handleBackofficeException_externalServiceUnavailable_returns503WithReason() {
        // GIVEN
        ExternalServiceUnavailableException ex = new ExternalServiceUnavailableException(
                "El servicio externo no esta disponible", new IllegalStateException("connection refused"));

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleBackofficeException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.SERVICE_UNAVAILABLE, "El servicio externo no esta disponible");
    }

    @Test
    @DisplayName("handleBackofficeException keeps the status of a generic BackofficeException")
    public void handleBackofficeException_genericStatus_keepsStatusAndReason() {
        // GIVEN
        BackofficeException ex = new BackofficeException(HttpStatus.TOO_MANY_REQUESTS, "Demasiadas solicitudes");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleBackofficeException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.TOO_MANY_REQUESTS, "Demasiadas solicitudes");
    }

    @Test
    @DisplayName("handleBackofficeException falls back to the reason phrase when there is no reason")
    public void handleBackofficeException_withoutReason_usesReasonPhrase() {
        // GIVEN
        BackofficeException ex = new BackofficeException(HttpStatus.BAD_REQUEST, null);

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleBackofficeException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.BAD_REQUEST, "Bad Request");
    }

    @Test
    @DisplayName("Spring resolves BackofficeException subclasses to the explicit handler")
    public void resolveMethod_backofficeException_prefersExplicitHandler() {
        // GIVEN
        ExceptionHandlerMethodResolver resolver = new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

        // WHEN
        Method resolved = resolver.resolveMethod(new ResourceNotFoundException("No existe"));

        // THEN
        assertNotNull(resolved);
        assertEquals("handleBackofficeException", resolved.getName());
    }

    @Test
    @DisplayName("Spring keeps resolving a plain ResponseStatusException to its own handler")
    public void resolveMethod_plainResponseStatusException_keepsGenericHandler() {
        // GIVEN
        ExceptionHandlerMethodResolver resolver = new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

        // WHEN
        Method resolved = resolver.resolveMethod(new ResponseStatusException(HttpStatus.CONFLICT, "Conflicto"));

        // THEN
        assertNotNull(resolved);
        assertEquals("handleResponseStatusException", resolved.getName());
    }

    @Test
    @DisplayName("handleRequestBindingException answers 400 naming the missing header")
    public void handleRequestBindingException_missingHeader_returns400WithHeaderName() {
        // GIVEN
        MissingRequestHeaderException ex =
                new MissingRequestHeaderException("Idempotency-Key", mock(MethodParameter.class));

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleRequestBindingException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.BAD_REQUEST, "Falta el encabezado obligatorio Idempotency-Key");
    }

    @Test
    @DisplayName("handleRequestBindingException answers 400 naming the missing parameter")
    public void handleRequestBindingException_missingParameter_returns400WithParameterName() {
        // GIVEN
        MissingServletRequestParameterException ex = new MissingServletRequestParameterException("limit", "Integer");

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleRequestBindingException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.BAD_REQUEST, "Falta el parametro obligatorio limit");
    }

    @Test
    @DisplayName("handleRequestBindingException answers 400 without echoing the unconvertible value")
    public void handleRequestBindingException_typeMismatch_returns400WithoutValue() {
        // GIVEN
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "no-es-fecha", LocalDateTime.class, "from", mock(MethodParameter.class),
                new IllegalArgumentException("parse error"));

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleRequestBindingException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.BAD_REQUEST, "El parametro from tiene un formato invalido");
        assertFalse(response.getBody().getMessage().contains("no-es-fecha"));
    }

    @Test
    @DisplayName("handleRequestBindingException answers 400 for a malformed request body")
    public void handleRequestBindingException_unreadableBody_returns400() {
        // GIVEN
        HttpMessageNotReadableException ex =
                new HttpMessageNotReadableException("JSON parse error", mock(HttpInputMessage.class));

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleRequestBindingException(ex);

        // THEN
        assertErrorApi(response, HttpStatus.BAD_REQUEST, "El cuerpo de la solicitud es invalido o esta mal formado");
    }

    @Test
    @DisplayName("handleValidationExceptions hides Spring's conversion text on binding failures")
    public void handleValidationExceptions_bindingFailure_returnsFieldNameWithoutValue() {
        // GIVEN
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        FieldError bindingFailure = new FieldError("auditQueryDto", "from", "no-es-fecha", true,
                new String[] {"typeMismatch"}, null, "Failed to convert property value of type String");
        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(bindingFailure));

        // WHEN
        ResponseEntity<ErrorApi> response = exceptionHandler.handleValidationExceptions(ex);

        // THEN
        assertErrorApi(response, HttpStatus.BAD_REQUEST, "El parametro from tiene un formato invalido");
    }

    private void assertErrorApi(ResponseEntity<ErrorApi> response, HttpStatus status, String message) {
        assertEquals(status, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(status.value(), response.getBody().getStatus());
        assertEquals(status.getReasonPhrase(), response.getBody().getError());
        assertEquals(message, response.getBody().getMessage());
        assertNotNull(response.getBody().getTimestamp());
    }
}
