# SKILL — Agregar un endpoint REST (de punta a punta)

Ejemplo: `GET /api/backoffice/reports/courses/{courseId}/teacher` en el contexto `reporting`.

## 0. Antes de escribir

- Confirmá en `docs/Task/` o `docs/sprint03/` que la tarea es tuya.
- Definí **quién** puede llamarlo: `ADMIN`, `ADMIN_OR_PROFESSOR`, `PROFESSOR` o un servicio (`MS`)
  con scope.
- Definí si lee o escribe. Si escribe y emite evento, el outbox es obligatorio.

## 1. Controller

- Paquete: `reporting/controllers/<área>/` o `administration/controllers/<área>/`.
- `@RestController` + `@RequestMapping` con el prefijo canónico y, si el área tiene alias legacy, el
  segundo path:

  ```java
  @RequestMapping({
      "${app.api.private-path:/api/backoffice}/reports",
      "/api/reports"
  })
  ```

- El método recibe DTOs, valida con `@Valid` y delega en la interfaz del servicio.
- Autorización explícita:

  ```java
  @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR)
  ```

  Si el endpoint es de servicio, usá la expresión de scopes (`PARAMETER_READERS` o la que
  corresponda).
- Documentá con `@Operation`, `@ApiResponse` (incluidos los errores con `ProblemDetail`) y los
  esquemas de request/response.
- **Sin lógica de negocio ni repositorios** en el controller.

## 2. DTOs

- En `reporting/dtos/<área>/` o `administration/dtos/<área>/`.
- **Todo campo de más de una palabra lleva `@JsonProperty("snake_case")`**, campo por campo.
- Validaciones de entrada con Jakarta Validation (`@NotNull`, `@Min`, `@Size`, ...).
- No expongas entidades JPA: el DTO de respuesta se arma en el mapper o en el servicio.

## 3. Servicio

- Interfaz en `<contexto>/services/` e implementación en `<contexto>/services/impl/`.
- Inyección por constructor (`@RequiredArgsConstructor`, campos `private final`).
- `@Transactional(readOnly = true)` para lecturas; `@Transactional` para escrituras.
- Si la operación es de reportes, **el acceso a datos pasa por el `ReportScopeResolver`** para que
  la RLS aplique `app.current_course`. No consultes tablas de `reporting` sin ese contexto.
- Si escribe y emite evento, seguí `SKILL-evento.md` (outbox en la misma transacción).

## 4. Persistencia

- Entidad en `<contexto>/entities/` con `@Getter`/`@Setter`/`@NoArgsConstructor`, sin `@Data`.
- Repositorio Spring Data en `<contexto>/repositories/`.
- Si es una lectura nueva del read model, preferí una query de agregación antes que cargar filas y
  agregar en Java.
- Si necesitás una tabla o columna, creá la migración con `SKILL-migracion-flyway.md`.

## 5. Errores

- Recurso inexistente: `ResourceNotFoundException` con su `BackofficeErrorCode`.
- Regla violada: `BusinessRuleViolationException` o `BusinessConflictException`.
- Nunca `ResponseStatusException` con texto libre; el contrato es `ProblemDetail`
  (ver `rules/RULES-errores.md`).

## 6. Tests

- Unitario del servicio: reglas, bordes y autorización crítica.
- Integración: `MockMvc` + Testcontainers (Postgres; Kafka si publica/consume).
- Cubrí al menos: happy path, 400 de validación, 401 sin headers, 403 con rol insuficiente y 404.
- Si el endpoint toca reportes, un test de RLS con un rol sin `SUPERUSER`.

## 7. Cierre

- Actualizá `docs/backend/docs/05-endpoints.md` (método, ruta, rol/scope, request, response, errores).
- Si agregaste un flag, una tabla o un topic, actualizá `04-modelo-datos.md`, `08-eventos-kafka.md`
  y `09-despliegue.md` según corresponda.
- `./mvnw verify` tiene que pasar.
