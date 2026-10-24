# SKILL — Errores con `ProblemDetail` (RFC 9457)

> Regla imperativa: `rules/RULES-errores.md` · Detalle del contrato: `docs/backend/docs/05-endpoints.md`.

## Cuándo usar cada pieza

| Situación | Qué usar |
|---|---|
| Recurso que no existe | `ResourceNotFoundException` |
| Conflicto de estado (duplicado, versión vieja, ya procesado) | `BusinessConflictException` |
| Regla de negocio violada | `BusinessRuleViolationException` |
| Otro micro no responde / timeout | `ExternalServiceUnavailableException` |
| Validación de forma | Jakarta Validation en el DTO + handler global |
| 401 / 403 | `ErrorApiSecurityHandler` (ya está en la cadena) |

## Paso 1 — ¿Hace falta un código nuevo?

Buscá en `common/exceptions/BackofficeErrorCode`. Si ninguno representa el caso:

```java
BACKOFFICE_EXPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "Export not found"),
```

- Nombre en `SCREAMING_SNAKE_CASE`, con prefijo de dominio (`BACKOFFICE_...`).
- Descripción corta en inglés.
- `HttpStatus` correcto (no uses 200 para un error).
- **No reutilices** un código con otro significado: el frontend mapea i18n por `code`.

## Paso 2 — Lanzá la excepción con contexto

```java
throw new ResourceNotFoundException(
        BackofficeErrorCode.BACKOFFICE_EXPORT_NOT_FOUND,
        Map.of("export_id", id.toString()),
        "Export " + id + " was not found");
```

- `params` es lo que el frontend interpola; no metas PII.
- El `detail` nombra el campo/recurso como viaja en el cable (`export_id`, `max_tokens`).

## Paso 3 — Validaciones de request

- Anotá el DTO (`@NotBlank`, `@Min`, `@Max`, `@Size`, `@Pattern`).
- El `GlobalExceptionHandler` las convierte en `400` con
  `code=VALIDATION_ERROR` y `errors=[{field, code, params}]`.
- No agregues `try/catch` en el controller para devolver un mapa a mano.

## Paso 4 — Errores de un servicio externo

```java
catch (RestClientException ex) {
    throw new ExternalServiceUnavailableException(
            BackofficeErrorCode.SERVICE_UNAVAILABLE,
            Map.of("service", "t02"),
            "Course service is unavailable",
            ex);
}
```

- No propagues el body del otro micro ni su stack trace.
- Los reintentos los maneja el cliente (`IdempotentRetryInterceptor`), no el controller.

## Paso 5 — OpenAPI

- Declará las respuestas de error del endpoint con `@ApiResponse` y el esquema `ProblemDetail`.
- Los helpers están en `configs/OpenApiResponses`.
- **Deuda conocida:** varias anotaciones viejas todavía declaran `ErrorApi`. Si tocás ese endpoint,
  migralas a `ProblemDetail`; no agregues `ErrorApi` nuevo.

## Paso 6 — Test

```java
mockMvc.perform(get("/api/backoffice/reports/exports/{id}", id)
                .header("X-User-Id", "admin-1")
                .header("X-User-Roles", "ADMIN"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("BACKOFFICE_EXPORT_NOT_FOUND"))
        .andExpect(jsonPath("$.params.export_id").value(id.toString()))
        .andExpect(jsonPath("$.message").exists());
```

Cubrí también: 400 de validación, 401 sin headers y 403 con rol insuficiente.

## Checklist

- [ ] `Content-Type: application/problem+json`.
- [ ] `code` del enum, no un texto libre.
- [ ] `params` y `errors` útiles para i18n.
- [ ] `error`/`message` presentes por compatibilidad.
- [ ] Sin stack trace, SQL ni secretos.
- [ ] 401/403 con el mismo formato.
