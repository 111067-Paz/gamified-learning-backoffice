# RULES — Contrato de error (RFC 9457)

> Fuente de verdad: `controllers/GlobalExceptionHandler`,
> `common/exceptions/BackofficeErrorCode` y `configs/ErrorApiSecurityHandler`.

1. **Todo error HTTP responde `application/problem+json`** con un `ProblemDetail` (RFC 9457). No
   se responde `Map<String, Object>`, texto plano, HTML ni el `ErrorApi` “pelado”.
2. **Campos del body:**

   ```json
   {
     "type": "about:blank",
     "title": "Bad Request",
     "status": 400,
     "detail": "max_tokens must be between 1 and 100000",
     "instance": "/api/backoffice/parameters/PAR-14",
     "code": "VALIDATION_OUT_OF_RANGE",
     "params": { "field": "max_tokens" },
     "errors": [
       { "field": "max_tokens", "code": "VALIDATION_OUT_OF_RANGE", "params": {} }
     ],
     "timestamp": "2026-10-23T16:20:00Z",
     "error": "Bad Request",
     "message": "max_tokens must be between 1 and 100000"
   }
   ```

   - `type` es `about:blank`; `title` es la razón HTTP; `instance` es la URI de la petición.
   - `code` es el valor de `BackofficeErrorCode` (enum, `SCREAMING_SNAKE_CASE`).
   - `params` es el mapa de interpolación para i18n del frontend.
   - `errors` es la lista por campo, cada ítem con `{field, code, params}`.
   - `timestamp` es ISO-8601 UTC.
   - `error` y `message` se mantienen **solo por compatibilidad** con el frontend y el `ErrorApi`
     de cátedra: no son el contrato nuevo. No los uses como fuente de verdad.
3. **`ErrorApi` no se elimina pero tampoco se usa para errores nuevos.** El DTO sobrevive por
   compatibilidad; el handler y el filtro de seguridad emiten `ProblemDetail`.
4. **401 y 403 los emite `ErrorApiSecurityHandler`**, no el `@RestControllerAdvice`, porque ocurren
   antes de llegar al controller. Deben tener el mismo formato y `code`
   `UNAUTHENTICATED` / `FORBIDDEN`.
5. **Las excepciones de negocio extienden `BackofficeException`** y llevan un
   `BackofficeErrorCode`; no inventes un `ResponseStatusException` suelto con un texto libre.
   Jerarquía disponible: `ResourceNotFoundException`, `BusinessConflictException`,
   `BusinessRuleViolationException`, `ExternalServiceUnavailableException`.
6. **Un código nuevo se agrega al enum** con su `HttpStatus` y una descripción en inglés. No se
   reutiliza un código con otro significado.
7. **El mensaje nombra el campo como viaja en el cable** (`max_tokens must be between 1 and 100000`,
   no `maxTokens`).
8. **Nunca expongas** stack traces, SQL, nombres de tablas internas, secretos ni datos de otro
   curso. Un 500 devuelve un `detail` genérico y el detalle real queda en el log.
9. **Los errores de validación de Jakarta** se traducen a `VALIDATION_REQUIRED`,
   `VALIDATION_INVALID_FORMAT`, `VALIDATION_OUT_OF_RANGE`, etc. No devuelvas el mensaje crudo del
   `Validator` como `code`.
10. **Los endpoints externos que fallan** (T02, T07, GitHub) se traducen a
    `SERVICE_UNAVAILABLE` / `BAD_GATEWAY` / `TIMEOUT`. No propagues el body del otro micro.
11. **Un 404 de recurso propio** usa `*_NOT_FOUND`; un 404 de ruta usa `ROUTE_NOT_FOUND`.
12. **OpenAPI:** todo endpoint nuevo declara sus respuestas de error con `@ApiResponse` y el
    esquema `ProblemDetail` (helpers en `configs/OpenApiResponses`).
