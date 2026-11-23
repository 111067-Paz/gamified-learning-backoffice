# 05 — Endpoints y autorización

> Inventario real de `develop` al 02/11/2026 (`cc5c1dfb`): **30 controladores** y **79
> operaciones**, incluyendo `PingController` y `/ping` (29 y 78 sin ping; los alias legacy no se
> cuentan de nuevo). El corte histórico del 27/10 (28 y 71) está en
> [14](14-avances-y-pendientes.md). La fuente siempre actualizada es `/v3/api-docs` y
> `/swagger-ui.html`.
>
> La columna **Rol** de las tablas describe la decisión legacy por rol. Los endpoints adoptados
> llevan además `@RequirePermission` con un código `backoffice.*`; ese permiso decide solo con
> `authz.mode=on` (ver [07](07-seguridad.md#organización-y-permisos)).

## Prefijos y alias

| Prefijo | Uso |
|---|---|
| `/api/backoffice/**` | Prefijo canónico (`app.api.private-path`) |
| `/api/backoffice/public/**` | Prefijo anónimo (`app.api.public-path`) |
| `/api/administration/parameters/**` | Alias legacy de parámetros (se mantiene mientras el front migra) |
| `/api/reports/**` | Alias legacy de reportes |

El Gateway de T01 rutea `/api/backoffice/**` **sin reescribir el path**. Los alias apuntan al mismo
controlador; no son endpoints nuevos.

## Autenticación y autorización

Todas las rutas privadas exigen identidad inyectada por el Gateway (`X-User-Id` y
`X-User-Roles`, o `X-Principal-Type: service` + `X-Service-Scopes`). El servicio **no valida JWT**:
autoriza localmente con `@PreAuthorize`.

| Expresión | Quién pasa |
|---|---|
| `ADMIN` | `hasRole('ADMIN')` |
| `ADMIN_OR_PROFESSOR` | `hasAnyRole('ADMIN','PROFESSOR')` |
| `ADMIN_PROFESSOR_OR_GESTOR` | `hasAnyRole('ADMIN','PROFESSOR','GESTOR')`: el GESTOR sin rol ADMIN ni PROFESSOR solo lee los cursos donde T02 confirma su asignación activa (`ReportScopeResolverImpl`); un permiso amplio de reportes no le da alcance de organización |
| `PARAMETER_READERS` | ADMIN/PROFESSOR, o `MS` con `backoffice.parameters.read` (o el legacy `SCOPE_READ_PARAMS`) |
| `GIT_ORGANIZATION_REPOSITORY_READER` | `MS` con `backoffice.git.organization-repository.read`; la organización llega en el query `organization_id` |
| `SETTINGS_READERS` | `isAuthenticated()`: cualquier persona o servicio autenticado; sin scope específico |
| `PERSONS_ONLY` | `hasAnyRole('ADMIN','GESTOR','PROFESSOR','STUDENT')`: personas, sin tokens de servicio |

Roles reconocidos por el filtro: `ADMIN`, `GESTOR`, `PROFESSOR`, `STUDENT`; `MS` solo para tokens
de servicio. `PROFESOR` y `ALUMNO` **no** son roles válidos: el contrato es `PROFESSOR`/`STUDENT`.

Rutas anónimas: `/ping`, `/api/backoffice/public/**`, `/actuator/health*`,
`/actuator/info`, `/actuator/prometheus` (el scraper no envía los headers del Gateway; se alcanza por
el puerto de management, que no sale por el Gateway), `/v3/api-docs*` y `/swagger-ui*`.

## Resumen por grupo

| Grupo | Base | Operaciones | Rol mínimo |
|---|---|---:|---|
| Parámetros | `/parameters` | 15 | Lectura: `PARAMETER_READERS`; escritura y descarga: `ADMIN` con `@RequirePermission` |
| Sistema | `/system-settings` | 2 | Lectura: autenticado; escritura: `ADMIN` con `backoffice.settings.write` |
| Git por organización | `/git-integrations/organization-repository` | 4 + callback | `ADMIN` con contexto de organización; resolución M2M con scope |
| Auditoría | `/audit`, `/audit/users/export` | 2 | `ADMIN` |
| LLM | `/llm/**` | 16 | `ADMIN` |
| Contratos y frescura | `/reports/contracts`, `/reports/health/freshness`, `/reports/ingestion/events` | 3 | `ADMIN` |
| Monitor de ingesta | `/reports/ingestion/overview`, `/failures`, `/history`, `/history/{id}` | 4 | `ADMIN` (`backoffice.ingestion.read`) |
| Reportes dinámicos | `/reports/metrics`, `/reports/run`, `/reports/templates` | 7 | `ADMIN_PROFESSOR_OR_GESTOR` |
| Exportaciones | `/reports/exports` | 3 | `ADMIN_OR_PROFESSOR` |
| Panel, KPIs y resumen global | `/reports/courses/{courseId}/teacher`, `/reports/courses/{courseId}/kpis`, `/reports/platform`, `/reports/platform/kpis`, `/reports/platform/courses/query`, `/reports/platform/overview`, `/reports/platform/teacher` | 7 | `ADMIN_PROFESSOR_OR_GESTOR` (panel docente) / `ADMIN_OR_PROFESSOR` / `ADMIN` |
| Exportación de KPIs | `/reports/courses/{courseId}/kpis/export`, `/reports/platform/kpis/export` | 2 | `ADMIN_OR_PROFESSOR` / `ADMIN` |
| Alertas | `/reports/alerts`, `/reports/alerts/manual`, `/reports/alert-thresholds` | 17 | `ADMIN_OR_PROFESSOR` / `ADMIN` |
| Ping | `/ping` | 1 | Público |

## Parámetros

Base: `/api/backoffice/parameters` (alias `/api/administration/parameters`).

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| GET | `/parameters` | `PARAMETER_READERS` | `page`, `size` (default 100) | `PageDto<ParameterResponseDto>` | 200 / 400 |
| GET | `/parameters/{key}` | `PARAMETER_READERS` | `key` (ej. `PAR-13`) | `ParameterResponseDto` | 200 / 404 |
| GET | `/parameters/{key}/effective` | `PARAMETER_READERS` | `X-Organization-Id` obligatorio | `ParameterResponseDto` efectivo | 200 / 403 / 404 |
| PUT | `/parameters/{key}` | `ADMIN` | `UpdateParameterRequestDto` + `Idempotency-Key` | `ParameterResponseDto` | 200 / 400 / 404 / 409 / 422 |
| DELETE | `/parameters/{key}` | `ADMIN` | — | `ParameterResponseDto` (override eliminado o definición tenant dada de baja) | 200 / 403 / 404 / 409 |
| GET | `/parameters/{key}/history` | `ADMIN` | `page`, `size` (default 10) | `PageDto<ParameterHistoryResponseDto>` | 200 / 400 |
| POST | `/parameters` | `ADMIN` | `ParameterDefinitionRequestDto` | `ParameterDefinitionResponseDto` | 201 / 400 / 403 / 409 |
| GET | `/parameters/definitions` | `PARAMETER_READERS` | — | `List<ParameterDefinitionResponseDto>` | 200 |
| GET | `/parameters/definitions/{key}` | `PARAMETER_READERS` | — | `ParameterDefinitionResponseDto` | 200 / 404 |
| GET | `/parameters/capabilities?owner=T0X` | `PARAMETER_READERS` | `owner` obligatorio | `ParameterCatalogResponseDto` | 200 / 400 |
| GET | `/parameters/course-defaults` | `PARAMETER_READERS` | — | `List<CourseParameterDefaultDto>` | 200 |
| GET | `/parameters/course-defaults/effective` | `PARAMETER_READERS` | `X-Organization-Id` obligatorio | `List<CourseParameterDefaultDto>` efectivo | 200 / 403 |
| GET | `/parameters/course-defaults/{key}` | `PARAMETER_READERS` | — | `CourseParameterDefaultDto` | 200 / 404 |
| POST | `/parameters/{key}/validate` | `PARAMETER_READERS` | `ValidateParameterRequestDto` (body opcional) | `ValidationResult` | 200 |
| GET | `/parameters/export` | `ADMIN` (`backoffice.parameter.read`) | `type` obligatorio (`SYSTEM` o `COURSE`), `format` (`csv` por defecto, `pdf`, `xlsx`) | archivo | 200 / 400 / 403 |

`GET /parameters/export` descarga una pestaña del catálogo: las mismas filas que `GET /parameters`
(valores efectivos de la organización del header, o los de plataforma sin él), filtradas por
`parameter_type`, sin importar su estado. Un parámetro dado de baja sale con estado `Inactivo` y
cualquier otro con `Activo`, como el filtro de la pantalla. Columnas: Clave, Nombre, Descripción,
Valor, Versión (numérica en Excel), Estado, Consumidores y Actualizado; el valor que no es texto se
escribe como el JSON guardado y las filas siguen el orden de la pantalla (el número de la clave). El
archivo no lleva quién cambió un parámetro. Se llama `export_parameters_{system|course}_<yyyyMMdd_HHmmss>.<ext>`,
sale sin caché, y un `type` ausente o desconocido y un `format` desconocido responden 400. Usa los
mismos escritores CSV/PDF/XLSX que el resto de las descargas (`ExportFileWriters`); el JSON de la
pantalla se arma en el navegador y no pasa por este endpoint. El literal `/export` precede a
`/{key}`, así que una clave que se llame `export` no se puede leer por clave.

`GET /parameters` omite PAR-26 (se administra desde SYS-06). La lectura/escritura por clave,
el historial y las definiciones se conservan. El owner canónico de T08 es `T08_ACCOUNTING`.

**Listados paginados.** `GET /llm/models`, `GET /llm/providers` y `GET /llm/provider-credentials`
responden siempre `{content, page, size, total_elements, total_pages}` (`PageDto`).
`GET /parameters` y `GET /parameters/{key}/history` lo responden **solo si llega `page` o
`size`**; sin ninguno de los dos devuelven el arreglo completo de siempre (compatible con los
consumidores actuales, review de la PR #360). Son dos mappings del mismo path:
`params = {"!page", "!size"}` para el arreglo y el general para el sobre. **El arreglo es
transitorio (deprecado):** cuando el frontend y los ocho consumidores envíen `page`/`size`, se
borran los dos métodos sin paginar (`findAll()` y `findHistoryByKey(key)` del controller y del
servicio) y el sobre queda como única respuesta, tal como piden #346 y #347.

| Endpoint | `size` por defecto | Orden fijo |
|---|---|---|
| `GET /parameters` | 100 (el catálogo entero en una página) | `key` ascendente |
| `GET /parameters/{key}/history` | 10 | `version` descendente (la más reciente primero) |
| `GET /llm/models` | 10 | orden de slot de T07 Evaluación LLM |
| `GET /llm/providers` | 10 | `provider_key` ascendente |
| `GET /llm/provider-credentials` | 10 | `credential_id` ascendente |

- Query: `page` (base cero, 0 a 1000000, por defecto 0) y `size` (1 a 100). Fuera de rango o no
  numérico responde `400` `application/problem+json`.
- Una página más allá de la última devuelve `content` vacío con los totales reales.
- En el historial, `previous_value` de la última fila de la página sale de la versión anterior,
  aunque caiga en la página siguiente.
- Consumidores (T01 Usuarios, T02 Cursos, T03 Desafíos, T05 Prácticos, T07 Evaluación LLM,
  T08 Accounting, T09 Mercado, T10 Roadmap): siguen leyendo el arreglo; quien migre al sobre
  lee `content` y, si `total_pages > 1`, recorre las páginas.

Los GET `/parameters/definitions`, `/parameters/capabilities`, `/parameters/course-defaults` y
`/parameters/course-defaults/{key}` son lecturas globales de catálogo/default de plataforma y
funcionan sin organización. `GET /parameters` y `GET /parameters/{key}` devuelven defaults de
plataforma sin header y valores efectivos cuando llega `X-Organization-Id`; el endpoint explícito
`/effective` siempre exige ese header. Las operaciones de escritura, validación, historial y
exportes tenant requieren organización. El header confiable es la fuente de contexto; el query
`organization_id`, si aparece, solo se compara: un mismatch responde `403` `organization-mismatch`,
y una operación tenant de servicio sin header responde `403` `organization-required` como
`application/problem+json`.

`POST /parameters` crea una definición de plataforma sin header, o una definición tenant con header.
En modo tenant, una clave libre debe cumplir `org.<name>`, ser `COURSE`, omitir
`owner_microservice` (Backoffice fija `T12_BACKOFFICE`) y usar un tipo de valor admitido. Una clave
declarada por un micro requiere una capacidad `OFFERED` con `scope=ORGANIZATION`; el alcance omitido
en el evento de catálogo se interpreta como `ORGANIZATION`, mientras `PLATFORM` no admite alta
tenant. `GET /parameters/definitions/{key}`, listar, actualizar, borrar y consultar historial solo
resuelven definiciones y filas de la organización del header; una clave `org.*` de otra organización
responde 404.

Courses puede validar un override de cohorte `org.*` con `POST /parameters/{key}/validate`; la clave
debe ser `COURSE`. Backoffice devuelve las reglas y la versión tenant, mientras Courses conserva la
persistencia del valor por cohorte en su mecanismo actual.

`PUT /parameters/{key}` y `DELETE /parameters/{key}` operan sobre la organización activa (V151) y
exigen contexto de organización; el catálogo compartido nunca se escribe desde ese contexto (PR #288
y #292). `DELETE` elimina el override de la organización, registra la baja en
`organization_parameter_history` con una versión nueva y devuelve el parámetro tal como lo ve la
organización. Si la clave es una definición propia de la organización (`org.*`), la deprecia. Una clave
de plataforma sin override responde `403` y cualquier otra sin override, `409`; la descripción OpenAPI
del endpoint ya refleja ese comportamiento.

**`UpdateParameterRequestDto`**: `value` (obligatorio, JSON libre) y `reason` (opcional, ≤ 500).
**`ParameterResponseDto`**: `key`, `name`, `description`, `value`, `version`, `status`, `value_type`,
`consumers`, `parameter_type`, `updated_at`, `owner_microservice`, `origin`, `readiness`,
`organization_id`, `scope`, `dynamic`, `drift`.
**`ParameterDefinitionRequestDto`**: `param_key`, `name`, `description`, `owner_microservice`
(`T01_USERS`…`T12_BACKOFFICE` para plataforma/capacidad; opcional para `org.*`),
`parameter_type` (`COURSE`/`SYSTEM`), `value_type`
(`INTEGER`/`DECIMAL`/`BOOLEAN`/`STRING`/`OBJECT`/`ARRAY`), `validation_rules`, `default_value`.
**`ValidationResult`**: `valid`, `errors[]` (`field`, `code`, `params`, `message`), `global_version`.

## Sistema

| Método | Path | Rol | Request | Response |
|---|---|---|---|---|
| GET | `/system-settings` | Cualquier identidad autenticada, sin scope específico | — | `List<SystemSettingResponseDto>` (`key`, `value`, `version`) |
| PUT | `/system-settings/{key}` | `ADMIN` | `UpdateSystemSettingRequestDto` (`value` libre) | `SystemSettingResponseDto` |

`SYS-07` acepta `null` para borrar el logo. `SYS-08` acepta `null` o una data URL base64 de
SVG/PNG/ICO/WebP de hasta 512 KiB para el favicon. Las reglas viven en `SystemSettingRules`.

## Git por organización

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| POST | `/git-integrations/organization-repository/installations` | `ADMIN` de la organización | Body opcional `{ "return_path": "/o/<slug>/admin/settings" }`; `organization` legacy se ignora | `StartInstallationResponseDto` (`authorization_url`, `expires_at`) | 201 / 400 / 409 / 503 |
| GET | `/git-integrations/organization-repository` | `ADMIN` de la organización | — | `GitIntegrationResponseDto` con `organization_id` | 200 / 404 |
| PUT | `/git-integrations/organization-repository` | `ADMIN` de la organización | `UpdateGitIntegrationRequestDto` (`enabled`) + `Idempotency-Key` | `GitIntegrationResponseDto` con `organization_id` | 200 / 404 / 409 |
| GET | `/git-integrations/organization-repository/resolved` | `GIT_ORGANIZATION_REPOSITORY_READER` | `organization_id` UUID obligatorio | `ResolvedGitIntegrationDto` con `organization_id` | 200 / 400 / 404 / 409 |
| GET | `/api/backoffice/public/git-integrations/github/callback` | público | `installation_id`, `setup_action`, `state` | redirect `302` al origen frontend configurado + `return_path` persistido con `result`; sin ruta persistida: `204` cancelación, `200` éxito | 302 / 204 / 200 / 400 / 409 / 422 |

> **Git por organización:** el tenant de una persona sale sólo de `X-Organization-Id`; nunca de body, query ni header libre. `POST /installations` sólo acepta `return_path` relativo con la allowlist `/o/<slug>/admin/settings` (sin host, query, fragmento, `..` ni segmentos codificados); un valor inválido es `400` y no crea flujo. La ruta se guarda con el flujo y el callback la usa bajo el origen configurado; la sesión del navegador no puede cambiarla. Sin ruta persistida no se inventa un redirect (`200`/`204`). El callback vincula el `installation_id` al `state` antes de la llamada remota, permite reintentar el mismo id, rechaza uno distinto y conserva el switch `enabled` al reinstalar. El login de organización de GitHub sale de la verificación contra Practical Challenges; el tenant de AulaQuest sale del flujo persistido. La verificación no acredita la propiedad externa de la instalación: rige el primer registro exitoso de `installation_id`, sin prueba de ownership externo. Los rechazos terminales del verificador son `400/404/422` (target no organización); `401/403` de autenticación M2M, los `5xx`/timeout/rate limit y la respuesta inconsistente del verificador son transitorios. La verificación saliente requiere el scope `practical-challenge.github.installation.verify` para `backoffice-service`; su grant debe comprobarse en plataforma y no se infiere del catálogo local.

**Callback compartido (#281):** si el `state` no pertenece a Backoffice y existe
`GIT_COURSE_CALLBACK_URL`, responde `302` a ese destino con `state` y, cuando llegan,
`installation_id`/`setup_action`. No consume ni valida el estado de Cursos; Cursos lo valida.
Un estado propio, incluso vencido, sigue el flujo local. Sin destino configurado se conserva
el tratamiento local anterior. El destino sale de configuración del servidor.

## Auditoría

| Método | Path | Rol | Query | Response |
|---|---|---|---|---|
| GET | `/audit` | `ADMIN` | `resource`, `actorId`, `eventType` (repetible o coma), `entityType` (repetible o coma), `courseId` (UUID), `from`, `to`, `q` (texto libre, ≤ 100), `sort` (`occurred_at`, `entity_key`, `entity_name`, `actor_name`, `event_type` o `entity_type`, con `,asc` o `,desc`; por defecto `occurred_at,desc`), `limit` (1..100, 50), `offset` (≥ 0) | `AuditPageDto` (`items`, `total`, `next_offset`, `sort_applied`) |
| POST | `/audit/users/export` | `ADMIN` (`backoffice.audit.read`, solo personas) | — (cuerpo `UsersAuditPdfRequestDto`) | `application/pdf` (`Content-Disposition: attachment`, `Cache-Control: no-store`) |

**PDF del historial de usuarios y accesos (#429).** El historial vive en users-service y no tiene una lectura
servicio a servicio, así que la pantalla de auditoría manda las filas que ya muestra y el Backoffice las imprime con
la portada de sus otros reportes. Cuerpo: `language` (`es`, `en` o `pt`; una región como `en-US` se ignora y otro
valor da español), `period` y `filters` (texto ya redactado, ≤ 500) y `rows` (obligatorio, ≤ 1000, cada una con
`changed_at`, `actor`, `action`, `kind`, `subject` y `changes`, ≤ 500 por celda). Los UUID que queden en un texto se
redactan como `[id]`. La portada dice que las filas son de la vista en pantalla y que el Backoffice no verificó su
contenido. Errores: 400 (sin `rows`, más de 1000 filas o un texto demasiado largo), 401 sin identidad del Gateway y
403 para una persona sin `backoffice.audit.read` o un microservicio. Se registra `REPORT_EXPORTED` con
`entity_key` `USERS_AUDIT` y, en el detalle, la cantidad de filas, el período, los filtros y el SHA-256 de los
bytes del PDF final (nunca las filas). Para cotejarlo con el registro, calcule el SHA-256 del archivo descargado.

Cada `AuditEntryDto`: `event_id`, `event_type`, `occurred_at`, `correlation_id`, `actor_id`, `role`,
`source`, `payload`, `entity_type`, `entity_key`, `summary_label`, `reason`, `actor_kind`, `actor_name`,
`course_id`, `old_value`, `new_value`.

`q` busca por coincidencia parcial, sin distinguir mayúsculas, en clave (`entity_key`), nombre histórico
(`entity_label`), autor (`actor_name`) y motivo (`reason`), además de coincidencia exacta en `actor_id`;
`%` y `_` se buscan literales. **No ignora tildes**: `maximo` no encuentra `máximo` (hace falta la extensión
`unaccent` de la base). `sort` ordena todo el historial en base de datos antes de paginar (`sort_applied`
siempre `true`; `sort=actor_id` no existe); un valor distinto de los listados responde 400 (un `sort` vacío
equivale a no enviarlo). `entity_name` y `actor_name` ordenan sin distinguir mayúsculas de minúsculas («alfa» va
antes que «Zeta»; los acentos sí cuentan), y `actor_name` deja los nulos al final (`NULLS LAST`) en ambos sentidos;
dentro de un mismo valor manda `occurred_at desc, id desc`. La tabla `administration.audit_entry` (V178/V179) es
estrictamente por organización (`organization_id NOT NULL`): las mutaciones puras de plataforma y las exportaciones de
plataforma sin cabecera `X-Organization-Id` quedan fuera de `audit_entry` (el omite emite `WARN` y suma la métrica
`backoffice_audit_skipped_total`). La exportación `PARAMETERS_AUDIT` (`CSV`, `PDF` y `XLSX`) **sí aplica** los mismos
filtros que `GET /audit` (`resource`, `actor_id`, `event_type`, `entity_type`, `course_id`, `from`, `to`, `q` y
`sort`) con tope de `20 000` filas (422 `BACKOFFICE_REPORT_TOO_LARGE` si los supera). Deja fuera las propias
exportaciones de reportes (`REPORT_EXPORTED`) salvo que `event_type` las pida; esa exclusión vale en la consulta, así
que también la respetan el chequeo de datos (422 `BACKOFFICE_EXPORT_NO_DATA`) y el tope.

**Contrato del archivo (cambió en 3.1.0 respecto de v3.0.0).** En `v3.0.0`, `PARAMETERS_AUDIT` leía el historial de
parámetros (`global_parameter_history` / `organization_parameter_history`) con 6 columnas:
`Clave, Versión, Valor, Motivo, Modificado por, Fecha`. En `3.1.0`, la exportación pasa a leer
`administration.audit_entry` con 8 columnas y encabezados en el idioma del pedido:
`Fecha, Evento, Tipo, Recurso, Antes, Después, Motivo, Responsable` (#423 consolidó este formato final tras un borrador
intermedio de 9 columnas en `develop`). El evento y el tipo salen en palabras y no como código, el recurso une nombre y
clave como «Nombre (CLAVE)», y Antes/Después son texto legible en lugar de JSON, sin los campos `id` ni `*_id`. Es un
archivo para personas: quien necesite los códigos y el JSON originales los tiene en `GET /audit`.

## Gobernanza LLM

Base: `/api/backoffice/llm`, todo `ADMIN` (alcance de organización vía permiso `backoffice.llm.write`).
Las mutaciones que escriben auditoría local (`POST /llm/models`, `POST /llm/models/{id}/activate`, `DELETE /llm/models/{id}`,
`POST /llm/provider-credentials`, `DELETE /llm/provider-credentials/{credentialId}`) validan `X-Organization-Id`, actor y
correlación **antes** de invocar a T07 para fallar antes de mutar el servicio remoto si falta contexto organizacional;
mientras T07 continúe operando con estado global único, la fila de `audit_entry` atribuye la acción al tenant activo y su
traza en `audit_entry` no implica aislamiento multi-tenant dentro de T07.

### Proveedores y credenciales

| Método | Path | Request | Response | Éxito |
|---|---|---|---|---|
| GET | `/llm/providers` | `page`, `size` (default 10) | `PageDto<ProviderSummaryDto>` | 200 / 400 |
| GET | `/llm/provider-credentials` | `page`, `size` (default 10) | `PageDto<ProviderCredentialSummaryDto>` | 200 / 400 |
| POST | `/llm/provider-credentials` | `CreateProviderCredentialRequestDto` (`provider_key`, `display_name`, `configuration`, `secrets`) | `ProviderCredentialSummaryDto` + `Location` | 201 |
| DELETE | `/llm/provider-credentials/{credentialId}` | — | — | 204 |
| POST | `/llm/provider-credentials/{credentialId}/discover-models` | — | `List<DiscoveredModelDto>` | 200 |
| POST | `/llm/provider-credentials/{credentialId}/test-model` | `TestModelRequestDto` (`model_id`, `slot`) | `TestModelResponseDto` | 200 |

### Modelos

| Método | Path | Request | Response | Éxito |
|---|---|---|---|---|
| GET | `/llm/models` | `page`, `size` (default 10) | `PageDto<LlmModelDto>` | 200 / 400 |
| GET | `/llm/models/active` | — | `LlmModelDto` | 200 / 204 |
| POST | `/llm/models` | `DeployModelRequestDto` (`credential_id`, `model_name`, `model_version`, `function`, `temperature`, `max_tokens`) | `LlmModelDto` | 201 |
| POST | `/llm/models/{id}/activate` | — | `LlmModelDto` | 200 |
| DELETE | `/llm/models/{id}` | — | — | 204 |
| GET | `/llm/models/active/calibration` | — | `ActiveModelCalibrationDto` (`model_id`, `run`, `tolerance`) | 200 / 204 |

`LlmFunction`: `TUTOR`, `EVALUATOR`, `GENERATOR`, `MODERATOR`.
`LlmModelStatus`: `PENDING_REVIEW`, `APPROVED`, `REJECTED`, `ACTIVE`, `RESERVE`, `RETIRED`.

### Golden set y calibración (fachada T07)

| Método | Path | Request | Response | Éxito |
|---|---|---|---|---|
| GET | `/llm/golden-set/profile` | — | objeto de T07 | 200 / 204 |
| GET | `/llm/golden-set/runs` | `page`, `size` (1–100, default 10) | `PageDto<objeto>` (`content`, `page`, `size`, `total_elements`, `total_pages`) | 200 / 400 |
| POST | `/llm/golden-set/runs` | `Idempotency-Key` opcional | objeto de T07 | 202 |
| GET | `/llm/golden-set/runs/{runId}` | `runId` UUID | objeto de T07 | 200 / 404 |

Los cuerpos se retransmiten tal como los devuelve T07: sus claves **no** se normalizan a
`snake_case` porque no hay DTO local.

`GET /llm/golden-set/runs` responde siempre el sobre paginado (como las listas de `/llm/providers`,
`/llm/provider-credentials` y `/llm/models`, #360): el Backoffice traduce `page`/`size` a `limit`/`offset` y le pide a T07 solo esa
página (`GET /admin/institutional-calibration/runs?limit=&offset=`, respuesta `{items, total, limit, offset}`),
en el orden de T07, sin reordenar. Si T07 ignora los parámetros y responde la lista completa (arreglo plano o
`items` sin `total`), el Backoffice corta la página localmente. Un `page` o `size` fuera de rango responde 400
`application/problem+json`. Es un cambio de contrato respecto del arreglo plano anterior (#383).

## Contratos, frescura e ingesta

| Método | Path | Rol | Query | Response |
|---|---|---|---|---|
| GET | `/reports/contracts` | `ADMIN` | — | `List<ReadContractResponseDto>` |
| GET | `/reports/health/freshness` | `ADMIN` | — | `List<SourceIngestionStatsDto>` |
| GET | `/reports/ingestion/events` | `ADMIN` | `sourceTeam`, `limit` (1..200, 50), `page` (0..1000, 0) | `List<IngestedEventDto>` |

`SourceIngestionStatsDto`: `source_team`, `last_event_at`, `events_processed`,
`duplicates_discarded`, `dead_lettered`, `stale`, `minutes_since_last_event`,
`threshold_minutes`, `events_last_hour`, `error_ratio`, `health_status`
(`HEALTHY`/`DEGRADED`/`STALE`).

### Monitor de ingesta por período (PR #294, V155)

Base: `/api/backoffice/reports/ingestion` (alias `/api/reports/ingestion`). Todas las operaciones
son `GET` y exigen `backoffice.ingestion.read` (legacy `ADMIN`).

| Path | Query | Response |
|---|---|---|
| `/overview` | `from`, `to` | `IngestionOverviewDto`: fuentes totales, activas, inactivas, con fallas, desconectadas y deshabilitadas; eventos procesados; fallos, abiertos y recuperados; `error_rate`; `last_processed_at` |
| `/failures` | `sourceTeam`, `status` (`FAILED`/`RECOVERED`), `stage` (`ENVELOPE`/`PAYLOAD`/`PROCESSING`), `eventType`, `q`, `from`, `to`, `page`, `size` | `IngestionPageDto<IngestionFailureDto>` |
| `/history` | `sourceTeam`, `eventType`, `q`, `from`, `to`, `page`, `size` | `IngestionPageDto<IngestedEventDto>` |
| `/history/{id}` | `id` UUID | `IngestedEventDetailDto` |

Cada fallo es una fila de `reporting.ingestion_failure` y no guarda el payload. Un fallo sin
organización resuelta (`organization_id` nulo) solo lo ve la plataforma, nunca una cuenta de
organización. Los fallos anteriores a V155 existen únicamente como `ingestion_counter.dead_lettered`.

`ReadContractResponseDto`: `source_team`, `source_name`, `topic`, `mechanism`, `event_types`,
`contract_status`, `contract_version`, `freshness`, `last_event_at`, `events_processed`,
`duplicates_discarded`, `dead_lettered`, `minutes_since_last_event`, `threshold_minutes`.

## Reportes dinámicos

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| GET | `/reports/metrics` | `ADMIN_PROFESSOR_OR_GESTOR` | — | `List<ReportMetricInfoDto>` | 200 |
| POST | `/reports/run` | `ADMIN_PROFESSOR_OR_GESTOR` | `ReportRunRequestDto` | `ReportRunResponseDto` | 200 / 400 / 422 |
| GET | `/reports/templates` | `ADMIN_PROFESSOR_OR_GESTOR` | — | `List<ReportTemplateDto>` | 200 |
| POST | `/reports/templates` | `ADMIN_PROFESSOR_OR_GESTOR` | `ReportTemplateDto` | `ReportTemplateDto` + `Location` | 201 |
| PUT | `/reports/templates/{id}` | `ADMIN_PROFESSOR_OR_GESTOR` | `ReportTemplateDto` | `ReportTemplateDto` | 200 |
| DELETE | `/reports/templates/{id}` | `ADMIN_PROFESSOR_OR_GESTOR` | — | — | 204 |
| PATCH | `/reports/templates/{id}/favorite` | `ADMIN_PROFESSOR_OR_GESTOR` | `ReportTemplateFavoriteRequestDto` (`favorite`) | `ReportTemplateDto` | 200 |

**`ReportRunRequestDto`**: `template_id`, `config` (`ReportConfigDto`), `page` (≥ 0), `size` (1..1000,
50), `sort[]` (hasta 5 claves `CLAVE[,asc|desc]`, métricas o dimensiones del informe), `order` (valores de
una dimensión en el orden a mostrar, sin filtrar), `include[]` (AND), `include_any[]` (OR, para una
búsqueda libre), `exclude[]` y `ranges[]` (`metric`, `min`, `max`, `min_exclusive`). Se aplican a todas
las filas antes de cortar la página. Una clave fuera del informe responde 400
`BACKOFFICE_REPORT_FILTER_NOT_ALLOWED`, y un elemento `null` en cualquiera de las listas, 400.
**`ReportConfigDto`**: `course_id`, `metrics[]`, `group_by[]`, `risk_levels[]`, `from`, `to`.
**`ReportRunResponseDto`**: `metrics`, `group_by`, `rows[]`, `unavailable_metrics`, `page`, `size`,
`total_elements` (filas que cumplen los filtros), `unfiltered_elements` (filas del informe) y `freshness`.

`ReportPeriodResolver` lee min/default/max de SYS-05 en cada pedido (#264). Si el setting no
es válido, `SystemSettingService` usa 7/30/180; si el servicio no existe o falla la lectura, el
último respaldo es `reporting.dynamic.*`. Los errores de período son `422` y exponen el límite
real en `params`.

Catálogo cerrado de métricas: `ACTIVE_STUDENTS`, `WEEKLY_ACTIVITY`, `RESOLUTION_PACE`,
`APPROVAL_RATE`, `FAILURE_RATE`, `AVG_RESOLUTION_TIME`, `XP_EARNED`,
`RISK_DISTRIBUTION`, `CSAT_SATISFIED_PCT`, `CSAT_DETRACTOR_PCT`, `SURVEY_RESPONSES`,
`SURVEY_ABSTENTIONS`, `PROMOTION_RATE`, `DROPOUT_RATE`, `LATE_SUBMISSIONS`.
Cada una informa `availability`: `AVAILABLE`, `AWAITING_CONTRACT` o `NOT_PROVIDED` (hoy ninguna responde
`NOT_PROVIDED`: el valor sigue en el contrato por compatibilidad).

`AI_TUTOR_USAGE` («Uso del tutor IA») se retiró del catálogo y `GET /reports/metrics` ya no lo lista. El valor
sigue en el enum porque las plantillas y las exportaciones guardadas lo nombran: un reporte que lo pida lo recibe
como métrica no disponible, igual que cualquier otra que no se puede calcular.

**Métricas de promoción y abandono** (`PROMOTION_RATE`, `DROPOUT_RATE`): vienen de los conteos de estado
académico final que Cursos agrega a `COURSE_COHORT_ARCHIVED` (`final_academic_status_counts`, código literal a
cantidad, y `validated_enrollments`, tpi-course#289; contrato en `V172`, hace falta
`INGESTION_T02_COHORT_ARCHIVED_ENABLED` para que haya datos). Cursos no clasifica los códigos: el Backoffice
decide cuáles son promoción y cuáles abandono (`reporting.dynamic.promoted-statuses`, por defecto `PROMOTED`, y
`reporting.dynamic.dropout-statuses`, por defecto `DROPPED_OUT`).

- Cada tasa es un porcentaje (un decimal) de las matrículas `VALIDATED` y activas de la cohorte al archivarse.
  Las bajas (`STUDENT_UNENROLLED`) no entran en el denominador ni se cuentan como abandono.
- Solo agregados, con el mismo mínimo de personas que las encuestas (PAR-18, sobre `validated_enrollments`): una
  cohorte por debajo deja sus celdas vacías. Se agrupan solo por `COURSE` o sin agrupar, y no admiten filtro por
  nivel de riesgo. Sin agrupar, el total suma **solo las cohortes que muestran sus valores**.
- El período del reporte no aplica: solo hay dato de cohortes archivadas, una cohorte activa o archivada antes de
  que Cursos enviara los conteos tiene celdas vacías.

**Entregas tardías** (`LATE_SUBMISSIONS`): cantidad de intentos entregados después de su fecha límite, tal como
los cuenta Prácticos (T05) en `GET /api/practical-challenge/courses/{courseId}/attempts/summary`
(tpi-practical-challenge#293; sus eventos no traen la fecha límite ni `is_late`). El Backoffice pide ese resumen
de cada curso conocido (`reporting.course_organization`) cada 30 minutos
(`REPORTING_PRACTICE_SYNC_ENABLED`, apagado por defecto; ver «09-despliegue») y guarda el último conteo en
`reporting.practice_course_summary` (`V174`, con RLS como los demás): solo conteos, nunca un intento ni un alumno.

- Es un número entero por curso, acumulado hasta la última actualización: el período del reporte no aplica y no
  se agrupa por semana ni por desafío, solo por `COURSE` o sin agrupar, sin filtro por nivel de riesgo. Sin agrupar
  suma los cursos que tienen conteo.
- Un curso sin intentos (`NO_DATA`) o sin actualizar todavía tiene la celda vacía, nunca cero. Solo el estado
  explícito `NO_DATA` borra el conteo de un curso: un cuerpo vacío, sin contadores o con un estado desconocido se
  descarta y el último conteo guardado queda como estaba.
- **Frescura.** La frescura de esta métrica no sale de los eventos de T05 sino del último refresco de los cursos que
  el reporte leyó (`synced_at`; el más viejo si lee varios, en el alcance del llamador): `as_of` es ese instante y
  `stale` pasa a `true` cuando tiene más de `REPORTING_PRACTICE_FRESHNESS_THRESHOLD_MINUTES` (90 por defecto, tres
  períodos del refresco). Sin ningún refresco la fuente `T05` queda `NO_EVENTS`. En un reporte mixto la fuente `T05`
  se suma a las demás y `threshold_minutes` sigue siendo PAR-23.
- **Disponibilidad.** El contrato de T05 sigue **pendiente** en `reporting.source_contract` (la `V174` no lo toca): el
  catálogo ofrece la métrica como `AWAITING_CONTRACT` en todos los entornos hasta que una migración posterior lo
  marque como acordado, lo que solo corresponde cuando el acceso con token de servicio esté funcionando
  (seguimiento en tpi-system-compose#387: T05 tiene que aceptar el alcance en plural y desplegarlo, el registro de
  compose tiene que ofrecerlo y dárselo a `backoffice-service`, y el Gateway tiene que dejarlo pasar).
- El token de servicio lleva la organización del curso y pide el alcance
  `practical-challenge.course-attempt-summaries.read` (`T05_SUMMARY_SCOPE`; en plural a propósito, porque el
  registro de compose no admite un alcance con el mismo texto que un permiso de persona); si T05 contesta
  401/403 o no responde, la corrida termina, queda en el log y la siguiente reintenta.

**Métricas de encuesta** (`CSAT_SATISFIED_PCT`, `CSAT_DETRACTOR_PCT`, `SURVEY_RESPONSES`,
`SURVEY_ABSTENTIONS`): vienen del resumen de encuesta cerrada que publica Cursos
(`SURVEY_SUMMARY_CLOSED`, contrato acordado en V170; hace falta `INGESTION_T02_SURVEY_ENABLED` para que haya datos).
Se calculan con las mismas reglas de anonimato que los KPI de CSAT (`CsatKpiCalculator`):

- Solo agregados, y solo si la encuesta cerró y la cantidad de **personas** que la entregaron llega al mínimo
  de PAR-18. Si no, **todas** las celdas del curso quedan vacías, también el conteo.
- Se agrupan solo por `COURSE` o sin agrupar. Sin agrupar, el total suma **solo los cursos que muestran sus
  valores**: los de encuesta abierta o por debajo del mínimo de PAR-18 no participan, así que no es el total
  de todas las cohortes (la nota de cada métrica en `GET /reports/metrics` lo dice). Con `risk_levels` se
  rechazan (400).
- **El período del reporte no se aplica**: la encuesta es la que cerró en cada curso.
- Mezcladas con métricas de actividad en un mismo reporte, comparten la fila del curso; el curso que una
  familia no tiene queda con la celda vacía. Aplican igual en el export `DYNAMIC_METRICS`: PAR-18 se lee
  antes de que el trabajo abra su transacción con el rol de RLS, que no puede leer los parámetros.
## Exportaciones

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| POST | `/reports/exports` | `ADMIN_OR_PROFESSOR` | `ExportRequestDto` | `ExportJobResponseDto` | 202 / 422 |
| GET | `/reports/exports/{id}` | `ADMIN_OR_PROFESSOR` | — | `ExportJobResponseDto` | 200 / 404 |
| GET | `/reports/exports/{id}/download` | `ADMIN_OR_PROFESSOR` | — | bytes + `Content-Disposition` | 200 / 404 / 409 / 410 |

**`ExportRequestDto`**: `export_type`, `format`, `course_id`, `language`, `filters` (`AuditExportFiltersDto`,
solo `PARAMETERS_AUDIT`), `config` (`ReportConfigDto`) y `template_id` (solo `DYNAMIC_METRICS`),
`organization_id` y `organization_summary` (solo `ORGANIZATION_SUMMARY`).

**Export `ORGANIZATION_SUMMARY`** (solo PDF): los cursos de una organización en un período.
`organization_summary` lleva `from`, `to` (días inclusivos, a lo sumo 366, `to` no futuro) y `courses`
(a lo sumo 200; campos base `id`, `name`, `cohort`, `status`, `start_date`, `end_date` y opcionales Day-0/Day-1
`subject_name`, `cohort_label`, `modality`, `visibility`, `enrollment_start_date`, `enrollment_deadline`,
`max_students`, `ai_enabled`, `authoring_enabled`, `calibration_status`, `git_organization`; `enrolled_students`
es `READ_ONLY` en OpenAPI/Jackson y siempre se resuelve del lado servidor desde `reporting.cohort_roster`,
dejando `null` cuando falta el dato). El PDF incluye el logo institucional (`SYS-07` con fallback global a T01),
grilla 2x4 de KPIs y marca de agua diagonal exclusiva de `ORGANIZATION_SUMMARY`.

| Sesión | Permiso | Organización |
|---|---|---|
| De organización | `backoffice.org-reports.read` (legacy `ADMIN`) | La del token; `organization_id` solo puede repetirla (otra → 403 `ORGANIZATION_MISMATCH`) |
| De plataforma | — | No usa este endpoint (403): tiene su ruta propia, abajo |

- Se imprimen los cursos que empiezan o terminan dentro del período. Sin ninguno → 422 `BACKOFFICE_EXPORT_NO_DATA`.
- Con `reporting.organization-summary.course-verification=enforce` (default) cada curso seleccionado se lee de
  course-service (`GET /course-cohorts/{id}?organization_id=…`, scope `course.cohorts.read`) **antes** de abrir
  la transacción del job. El job guarda el nombre, el estado y las fechas que responde Cursos, no los del pedido,
  y vuelve a seleccionar con esas fechas. La cohorte no tiene fuente en Cursos y queda vacía.
- Un 404 de Cursos que cumpla la firma de ausencia de cohorte descrita abajo → 403 `ORGANIZATION_MISMATCH` (`params.field =
  organization_summary.courses`). Cualquier otra falla (caída, token rechazado, 404 del Gateway) → 503
  `SERVICE_UNAVAILABLE`. En ningún caso se crea el job.
- Con `off` no se consulta Cursos: los cursos se imprimen como llegaron y el PDF lo aclara en una nota.
- El worker revalida al solicitante con `backoffice.org-reports.read` (legacy `ADMIN`), el mismo permiso del pedido.

**Informe de cualquier organización desde la plataforma.** El Gateway clasifica estas tres rutas como de
plataforma (tpi-api-gateway#94); el resto de `/reports/exports/**` sigue siendo de organización.

| Método | Ruta | Permiso | Body | Respuesta |
|---|---|---|---|---|
| POST | `/platform/organizations/{organizationId}/summary-exports` | `backoffice.platform-org-reports.read` (legacy `ADMIN`) | `from`, `to`, `language` opcional | 202 + `ExportJobResponseDto` / 400 / 403 / 404 / 422 / 503 |
| GET | `/platform/organizations/{organizationId}/summary-exports/{jobId}` | ídem | — | `ExportJobResponseDto` / 404 |
| GET | `/platform/organizations/{organizationId}/summary-exports/{jobId}/download` | ídem | — | PDF / 400 / 404 / 410 |

- Solo sesión de plataforma: una sesión de organización recibe 403, aunque tenga el rol `ADMIN` legacy.
- El pedido no lleva cursos. Backoffice lee las cohortes de la organización en una sola pasada paginada desde
  course-service (`GET /api/course/course-cohorts/by-organization?organization_id=...&page=...&size=100`,
  scope `course.cohorts.read`, misma visibilidad que Settings: `DRAFT`, `ACTIVE` y `ARCHIVED`, sin desactivadas
  y con `settings` incluidos directamente en cada ítem). No consulta `reporting.course_organization` ni
  requiere `course-ownership-reconciliation` para emitir el export, ni hace llamadas fallback por ID.
- En cada página valida `organization_id` e integridad de paginación (`total_pages`, `total_elements`, `page`,
  límite de tamaño de página y consistencia del conteo final con `total_elements`), luego filtra por período
  (inicio o fin dentro del rango inclusivo). Ante error en cualquier página, inconsistencia de paginación o
  desajuste de organización falla cerrado con 503 sin crear el job ni emitir un PDF parcial.
- **Firma de ausencia (selección explícita por organización, `GET /course-cohorts/{id}`):** HTTP 404 con un único
  objeto JSON UTF-8, sin claves duplicadas ni contenido sobrante. El clasificador solo analiza hasta 8 KiB del
  cuerpo **ya recibido**: no limita la recepción ni el almacenamiento en memoria del cliente HTTP. El código
  dedicado `COURSE_COHORT_NOT_FOUND` admite campos adicionales y no requiere la firma estándar; si incluye
  `status`, debe ser el entero 404. El código `NOT_FOUND` exige `status` entero 404, `type`
  `https://tpi.utn.frc/errors/resource-not-found`, `detail` igual a `Course Cohort not found` e `instance`
  exactamente igual a la ruta solicitada, sin query. Si el Gateway reescribe esa ruta, no se presume que la
  respuesta corresponde a la cohorte: un 404 no reconocido u otra falla de Cursos sigue siendo 503.
- Se imprimen los que empiezan o terminan en el período: ninguno → 422 `BACKOFFICE_EXPORT_NO_DATA`; más de 200 → 400.
- Con `course-verification=off` no hay de dónde leer los cursos: 503.
- El job queda en la organización (RLS) con `requester_role = PLATFORM_ADMIN`. Los GET solo devuelven los informes
  de plataforma del propio solicitante; cualquier otro job es 404, también para un `ADMIN`.
- El worker revalida con `backoffice.platform-org-reports.read` sin organización.

**Idioma (`language`).** `es` (default), `en` o `pt`; cualquier otro valor es un 400. El job lo guarda
(`export_job.language`, V173) y el PDF y el Excel escriben en ese idioma lo que rodea a la tabla: título,
descripción, etiquetas de las tarjetas, palabra «Reporte», pie de página, nombre de la hoja y nota. En
`ORGANIZATION_SUMMARY` también traduce encabezados, valores de celdas y fechas (`MM/dd/yyyy` en `en`,
`dd/MM/yyyy` en `es`/`pt`); en los demás tipos los encabezados y valores de tabla siguen en español (comparten CSV).

**Reporte sin datos.** Antes de crear el job, el backend cuenta las filas con la misma consulta y el mismo
alcance que usará el archivo. Si no hay ninguna responde **422 `BACKOFFICE_EXPORT_NO_DATA`** y no crea el job,
para CSV, PDF y XLSX. Vale para las exportaciones asíncronas de este endpoint; `CsatKpiExportServiceImpl` no
pasa por esta comprobación.
En un reporte `DYNAMIC_METRICS` el 422 trae en `params` lo que la pantalla necesita para explicar por qué: `unavailable_metrics`
(las métricas pedidas que hoy no se pueden calcular, como lista de códigos; falta si todas se pueden) y `minimum_sample` (PAR-18,
el mínimo de personas que piden las métricas agregadas). Los demás tipos responden `params` vacío.

**Export `DYNAMIC_METRICS`**: ejecuta el motor de `POST /reports/run` con la definición del pedido y escribe
**todas** sus filas (sin paginar) en CSV, PDF o Excel. El pedido lleva **exactamente una** de dos fuentes, con
los mismos nombres y reglas que `/reports/run`:

```json
{ "export_type": "DYNAMIC_METRICS", "format": "CSV",
  "config": { "course_id": "COH-2026-2W2", "metrics": ["APPROVAL_RATE"], "group_by": ["WEEK"],
              "from": "2026-10-01", "to": "2026-10-28" } }
```
```json
{ "export_type": "DYNAMIC_METRICS", "format": "XLSX", "template_id": 12 }
```

- El curso sale de la definición: sin `course_id` es toda la plataforma (solo ADMIN). Un `course_id` del
  pedido solo puede repetir el de la definición; si es otro, 400 `BACKOFFICE_EXPORT_COURSE_MISMATCH`.
- La plantilla es la del usuario que pide el export (otra o inexistente: 404). Se resuelve al pedirlo.
- Las reglas de la definición y los límites del período (SYS-05) se juzgan **al pedir el export**: un error
  responde 400, 403, 404 o 422 y no crea el job. El período queda resuelto (`from` y `to`) en
  `export_job.report_definition`.
- Columnas: una por dimensión del `group_by`, una por métrica que se puede calcular hoy (con su unidad) y
  `Período`. Una métrica no calculable no tiene columna; si no queda ninguna, 400
  `BACKOFFICE_REPORT_METRIC_REQUIRED` con `params.unavailable_metrics` (las métricas pedidas, que son las que no se pueden calcular).
  Sin dato es una celda vacía, nunca `0`.
- **El archivo no avisa qué métricas se omitieron.** `/reports/run` las informa en `unavailable_metrics` y
  el constructor del front deshabilita las que el catálogo no ofrece, así que solo se omiten en una
  definición vieja (una plantilla guardada antes de que cambiara el catálogo, por ejemplo).
- **Los nombres de los cursos.** Salen por su nombre cuando el `ExportNameResolver` lo conoce. Hoy el único
  que existe es `NoOpExportNameResolver`, que no resuelve nombres: un reporte de plataforma agrupado por
  curso los nombra por su posición («Curso 1», «Curso 2»…) y uno de un solo curso dice «Curso sin nombre».
  Para nombrarlos falta el adaptador a Cursos (T02). Un identificador nunca llega al archivo.
- Un valor del motor que el archivo no puede leer (una semana que no es una fecha, un nivel de riesgo que no
  existe) queda como celda vacía; el job no falla por eso.
- Sin `config` ni `template_id`, o con las dos: 400 `BACKOFFICE_REPORT_SOURCE_AMBIGUOUS`. `config` y
  `template_id` en otro tipo de export: 400 `BACKOFFICE_EXPORT_DEFINITION_NOT_ALLOWED`.
- Un reporte que supera los intentos permitidos (`reporting.dynamic.max-facts`) deja el job en `FAILED` con
  el mensaje del error de negocio en `error_message`.

**`ExportType`**: `COHORT_SUMMARY`, `TEACHER_PANEL`, `DYNAMIC_METRICS`, `PARAMETERS_AUDIT`,
`AI_CONSUMPTION_METRICS`, `STUDENTS_AT_RISK`.
**`ExportFormat`**: `CSV`, `PDF`, `XLSX`.
**`ExportStatus`**: `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `EXPIRED`.

## Panel y KPIs

| Método | Path | Rol | Query | Response |
|---|---|---|---|---|
| GET | `/reports/courses/{courseId}/teacher` | `ADMIN_PROFESSOR_OR_GESTOR` | — | `TeacherPanelResponseDto` |
| GET | `/reports/courses/{courseId}/kpis` | `ADMIN_OR_PROFESSOR` | — | `CsatKpiDto` |
| GET | `/reports/platform` | `ADMIN` (`backoffice.csat-platform.read`) | — | `List<CsatKpiDto>`: consolidado `ALL` y luego **todos** los cursos, sin paginar |
| GET | `/reports/platform/kpis` | `ADMIN` (`backoffice.csat-platform.read`) | — | `CsatKpiDto`: solo el consolidado (`course_id` `ALL`) |
| POST | `/reports/platform/courses/query` | `ADMIN` (`backoffice.csat-platform.read`) | body `CourseKpiPageRequestDto` (obligatorio; mínimo `{}`) | `PageDto<CsatKpiDto>`: una página de cursos, sin el consolidado |
| GET | `/reports/platform/overview` | `ADMIN` | — | `PlatformOverviewDto` |
| GET | `/reports/platform/teacher` | `ADMIN` (`backoffice.org-reports.read`) | — | `TeacherPanelResponseDto` |
| GET | `/reports/courses/{courseId}/kpis/export` | `ADMIN_OR_PROFESSOR` | `format` (`csv` por defecto, `pdf`, `xlsx`) | archivo |
| GET | `/reports/platform/kpis/export` | `ADMIN` | `format` | archivo |

`TeacherPanelResponseDto`: `course_id`, `students[]`, `risk_distribution`, `course_approval_rate`,
`freshness`, `lives_config` (`initial_lives`, `max_lives`, `source`).
Cada alumno del panel por curso agrega `current_lives`: entero ≥ 0 o `null` sin dato, que puede
superar `lives_config.max_lives`. No es el contador `lives_exhausted`. Se completa desde V51 y
se siembra en segundo plano con los flags de T08; ver `12-riesgo-read-model.md`.

`PlatformOverviewDto`: `generated_at`, `freshness`, `risk_distribution`, `active_students`,
`approval_rate`, `open_alerts`. Riesgo cuenta inscripciones; actividad cuenta alumnos distintos
en ventanas de 7/30 días; aprobación divide desafíos aprobados entre aprobados + reprobados.
Cada bloque informa `AVAILABLE`, `NO_DATA` o `INSUFFICIENT_SAMPLE` (PAR-18); en los dos últimos
sus valores son `null`. Alertas siempre es `AVAILABLE`, con 0 como conteo válido. No incluye
identidades ni IDs/nombres de curso. `/reports/platform` conserva CSAT. El panel docente de
toda la organización (`/reports/platform/teacher`, PR #290) reutiliza `TeacherPanelResponseDto` y
exige `backoffice.org-reports.read`.

`CsatKpiDto` (#307, V162): `course_id`, `status` (`AVAILABLE`, `INSUFFICIENT_SAMPLE`,
`AVAILABLE_AFTER_COURSE_CLOSE` o `NO_DATA`), `distribution`, `responses`, `abstentions`,
`satisfied_pct`, `detractor_pct`, `insufficient_sample`, `available_after_course_close`,
`participation` (`eligible`, `submissions`, `rate_pct`), `nps` (`score`, `promoters_pct`,
`passives_pct`, `detractors_pct`, `responses`, `distribution`), `targets` (`satisfied_pct`,
`detractor_pct`) y `freshness`. `participation` y `nps` son `null` mientras estén ocultos o sin
datos; `status` distingue `NO_DATA` de una muestra visible. Todo sale de conteos agregados.

**KPIs de la plataforma paginados (#440, #443).** `GET /reports/platform` sigue devolviendo la lista
completa (consolidado y todos los cursos), así que las pantallas que muestran una tabla usan estas dos rutas:

- `GET /reports/platform/kpis` devuelve solo el consolidado, el mismo que la primera entrada de
  `/reports/platform`. Sirve a la pestaña General, que no necesita la lista de cursos.
- `POST /reports/platform/courses/query` devuelve una página de los cursos, sin el consolidado. Es `POST`
  porque la pantalla puede enviar miles de identificadores, que no caben en una query string; solo lee y
  no guarda nada. Responde `PageDto<CsatKpiDto>` (`content`, `page`, `size`, `total_elements`,
  `total_pages`). El filtro y el orden se aplican **antes** de cortar la página, así que `total_elements`
  cuenta todos los cursos que cumplen y no solo los de la página.

`CourseKpiPageRequestDto` (cuerpo en `snake_case`). El cuerpo es **obligatorio**: lo que es opcional son sus
campos, así que para pedir la primera página de todos los cursos hay que enviar `{}`. Sin cuerpo responde 400.

| Campo | Valores | Efecto |
|---|---|---|
| `course_ids` | hasta 5000 ids de curso, cada uno de hasta 64 caracteres y no vacío | Los cursos a listar, en el orden en que se muestran cuando no hay `sort`. Ausente lista todos los cursos de la organización; vacío no lista ninguno. Los espacios se recortan y, si un id se repite, vale su primera posición. Un id que no es de la organización no aparece |
| `status` | `AVAILABLE`, `INSUFFICIENT_SAMPLE`, `AVAILABLE_AFTER_COURSE_CLOSE` o `NO_DATA`, sin distinguir mayúsculas de minúsculas | Solo los cursos con ese estado. Ausente o vacío no filtra |
| `sort` | `course_id`, `satisfied_pct`, `detractor_pct`, `responses`, `abstentions`, `nps`, `participation` o `status`, con `,asc` o `,desc` | Orden de las filas. Un valor oculto (`null`) queda al final en ambas direcciones y los empates conservan el orden de `course_ids` (o el de `course_id` si falta). `status` ordena por el orden del enum, no alfabéticamente: `AVAILABLE`, `INSUFFICIENT_SAMPLE`, `AVAILABLE_AFTER_COURSE_CLOSE`, `NO_DATA`; con `,desc` queda al revés. Ausente conserva el orden de `course_ids`, o el de `course_id` si falta |
| `page` | 0 a 1.000.000 (default 0) | Página, base cero |
| `size` | 1 a 100 (default 20) | Filas por página |

Los nombres y las fechas de los cursos viven en Cursos: la pantalla resuelve su búsqueda por nombre allá y
envía en `course_ids` los identificadores que coinciden, en el orden que quiere cuando ordena por nombre.
Un `page` o un `size` fuera de rango, un `status` o un `sort` no permitido, o un `course_ids` con un valor vacío
o con más de 5000 entradas, responde 400. Sin contexto de organización confiable responde 404, y sin rol `ADMIN`, 403.
Los valores de cada curso siguen las mismas reglas de visibilidad que la vista del curso (PAR-18 y encuesta
cerrada).

Una `page` más allá del final no da error: devuelve `content` vacío con los totales reales. La paginación acota
lo que viaja por la red, no el costo de cálculo: cada llamada calcula los KPIs de todos los cursos y recién
después filtra, ordena y corta la página, todo en memoria.

## Alertas

| Método | Path | Rol | Request / Query | Response | Éxito |
|---|---|---|---|---|---|
| GET | `/reports/alerts` | `ADMIN_OR_PROFESSOR` | `status` (`ACTIVE`/`RESOLVED`), `courseId` | `List<AlertResponseDto>` (**deprecado**, ver «Listas sin paginar») | 200 |
| GET | `/reports/alerts/paged` | `ADMIN_OR_PROFESSOR` | `page`, `size` (1–100, default 20), `status`, `courseId` | `AlertPageDto<AlertResponseDto>` | 200 / 400 |
| GET | `/reports/alerts/page` | `ADMIN` | `page`, `size` (1–100, default 10), `status`, `courseId`, `indicator` (exacto, código `AlertIndicator`; vacío no filtra, desconocido 400), `platform`, `q`, `indicators`, `courses`, `globalMatch`, `sort` (`indicator`, `status`, `current_value`, `triggered_at` o `notified_at`, con `,asc` o `,desc`) | `AlertPageDto<AlertResponseDto>` | 200 / 400 |
| GET | `/reports/alerts/manual/page` | `ADMIN` | `page`, `size`, `courseId`, `sort` (`title`, `notices_count` o `created_at`, con `,asc` o `,desc`) | `AlertPageDto<ManualAlertResponseDto>` | 200 / 400 |
| GET | `/reports/alerts/summary` | `ADMIN` | — | `AlertSummaryDto` (`active_alerts`, `manual_alerts`) | 200 |
| POST | `/reports/alerts/evaluate` | `ADMIN` | — | `List<AlertResponseDto>` | 200 |
| POST | `/reports/alerts/{id}/resolve` | `ADMIN` | — | `AlertResponseDto` | 200 |
| POST | `/reports/alerts/{id}/notify` | `ADMIN_OR_PROFESSOR` | `AlertNotificationRequestDto` (`student_ids[]`, `reason` ≤ 450) | `AlertResponseDto` | 200 |
| DELETE | `/reports/alerts/{id}` | `ADMIN` | UUID `id`; no body | Sin cuerpo; `ProblemDetail` en errores | 204 / 400 / 401 / 403 / 404 |
| POST | `/reports/alerts/manual` | `ADMIN_OR_PROFESSOR` | `ManualAlertRequestDto` + `Idempotency-Key` | `ManualAlertResponseDto` | 201 (200 si replay) |
| GET | `/reports/alerts/manual` | `ADMIN_OR_PROFESSOR` | `courseId` | `List<ManualAlertResponseDto>` | 200 |
| DELETE | `/reports/alerts/manual/{id}` | `ADMIN` | UUID `id`; no body | Sin cuerpo; `ProblemDetail` en errores | 204 / 400 / 401 / 403 / 404 |
| POST | `/reports/alert-thresholds` | `ADMIN` | `AlertThresholdRequestDto` | `AlertThresholdResponseDto` | 201 |
| GET | `/reports/alert-thresholds` | `ADMIN` | `courseId` | `List<AlertThresholdResponseDto>` | 200 |
| GET | `/reports/alert-thresholds/{id}` | `ADMIN` | — | `AlertThresholdResponseDto` | 200 / 404 |
| PUT | `/reports/alert-thresholds/{id}` | `ADMIN` | `AlertThresholdRequestDto` | `AlertThresholdResponseDto` | 200 |
| DELETE | `/reports/alert-thresholds/{id}` | `ADMIN` | — | — | 204 |

**Orden por columna (`sort`) de los historiales de alertas:** `/reports/alerts/page` y `/reports/alerts/manual/page`
ordenan **todo** el historial en la base y después paginan (no reordenan solo la página visible). Sin `sort` (o
vacío) rige el orden de siempre: `/page` por estado y luego lo más nuevo primero (`status asc, triggered_at desc,
id desc`), `/manual/page` lo más nuevo primero (`created_at desc, id desc`). El empate se desempata por
`triggered_at desc, id desc` (`/page`) o `created_at desc, id desc` (`/manual/page`), sin repetir el campo pedido.
Mayúsculas y minúsculas se ignoran; un campo o dirección fuera de la lista responde 400 `application/problem+json`
(`sort must be one of ...`). Límite aceptado: `indicator` y `status` ordenan por el código guardado
(`FAILURE_RATE`, `ACTIVE`, ...), no por la etiqueta traducida. En `notified_at` las alertas nunca notificadas van
**al final** en orden ascendente (`NULLS LAST`) y **al principio** en descendente (`NULLS FIRST`), como ordena
PostgreSQL por defecto y como las muestra la tabla del frontend.

**Rutas paginadas (25/10, #276):** `/page` pertenece al historial administrativo usado por
el panel FE. La consulta con alcance `ADMIN_OR_PROFESSOR` se publica en `/paged`; un docente
debe indicar un curso propio y nunca obtiene alcance global. Ambas rutas responden también
bajo `/api/reports/alerts`. No registrar dos métodos para el mismo GET/path: la autorización
de método no distingue mappings y Spring no puede iniciar el contexto. Si un consumidor de
la consulta docente usaba `/page`, debe migrar a `/paged`; las listas sin paginar no cambian.

**Listas sin paginar (#381, #382).** Ninguna de las dos recibe tope: cortar en silencio una lista que un
consumidor lee entera repite el problema que la paginación resuelve, así que el cambio de contrato se hace
con el consumidor, no contra él (mismo criterio que el arreglo transitorio de `GET /parameters`).

- `GET /reports/alerts` (alertas de umbral) está **deprecado**: no tiene paginación y el historial solo crece
  (una alerta resuelta se conserva y, si el umbral se vuelve a superar, se crea otra; mientras sigue superado
  se actualiza la misma). Se conserva sin cambios hasta que su consumidor conocido deje de leerlo: el banner
  del panel de administración del frontend, con `?status=ACTIVE`. Después se borra, como los arreglos
  transitorios de «Listados paginados». Los reemplazos no son equivalentes entre sí:

  | Ruta | Rol | Permiso | `size` | Orden |
  |---|---|---|---|---|
  | `/reports/alerts/paged` | `ADMIN_OR_PROFESSOR` | `backoffice.alerts.read` (el mismo del GET plano) | 1–100, por defecto 20 | `triggered_at desc` |
  | `/reports/alerts/page` | `ADMIN` | `backoffice.alert-history.read` (distinto) | 1–100, por defecto 10 | sin `sort`: estado y luego lo más nuevo primero; con `sort=triggered_at,asc`, lo más viejo primero |
  | `/reports/alerts/summary` | `ADMIN` | `backoffice.alert-history.read` | no pagina | solo el conteo `active_alerts`, sin ítems |

  `/paged` es el reemplazo para docentes y para quien ya tiene `backoffice.alerts.read`: migrar a `/page`
  sin `backoffice.alert-history.read`, o como docente, responde 403. Quien solo necesite un contador de activas puede leer
  `active_alerts` de `/summary`; quien necesite los ítems (como el banner) usa `/paged` o `/page`.
- `GET /reports/alerts/manual` (alertas manuales) **no se deprecó**: es la única lista de avisos manuales que
  pueden leer los docentes y no tiene versión paginada para ellos. El historial administrativo (`ADMIN`,
  `backoffice.alert-history.read`) ya está paginado en `/reports/alerts/manual/page`. No existe
  `/manual/paged` porque ningún consumidor conocido lo necesita hoy (el panel docente solo crea avisos con
  `POST`); si aparece uno, se agrega con el mismo patrón que `/paged`.

**Monitoring alert deletion:** `DELETE /api/backoffice/reports/alerts/{id}` also accepts
the legacy `/api/reports/alerts/{id}` prefix. It atomically sets `reporting.alert.deleted_at`,
preserving the row, lifecycle, threshold and notification metadata. Removed alerts are excluded
from operational lists, pages, counts, projections and evaluator lookups. Missing or already
removed alerts return 404 with `BACKOFFICE_ALERT_NOT_FOUND` and `alert_id`; invalid UUIDs return
400. A resolved alert that still exists can also be removed.

V56 limits the unique active-alert slot to non-deleted records. A continuing breach may create
another alert with a new ID; deletion neither disables the threshold nor retracts notices.
Dynamic updates protect the deletion marker from a stale evaluator write. Deploy this backend
and migration before the frontend action. The index rebuild takes a lock according to history
size; rolling back to code without the entity restriction makes stored removed rows visible again.
The command is isolated in `AlertDeletionController` / `AlertDeletionService`.

**Manual alert deletion (V175):** `DELETE /api/backoffice/reports/alerts/manual/{id}` (also under
`/api/reports/alerts/manual/{id}`, `ADMIN`, `backoffice.alert-management.write`) sets
`reporting.manual_alert.deleted_at` in one statement scoped to the caller's organization. The row stays:
the notices already sent are not retracted, and a retry with the same `Idempotency-Key` still replays the
stored alert (200, `replayed: true`) instead of sending the notices again. That is why the marker is
filtered per query and not with an entity restriction: `GET /manual`, `/manual/page` and the
`manual_alerts` counter of `/summary` skip removed alerts, while the idempotency lookup still finds them.
Missing, foreign or already removed alerts return 404 with `BACKOFFICE_ALERT_NOT_FOUND` and
`manual_alert_id`; invalid UUIDs return 400; a `PROFESSOR` (even the author) gets 403. Deploy this
backend and V175 before the frontend action.

**`AlertThresholdRequestDto`**: `indicator`, `course_id` (null = global), `min_value`, `max_value`,
`enabled`, `duration_minutes`.

**Duración sostenida (H-10 / #13202):** `duration_minutes` es opcional; null activa
la alerta en la primera evaluación fuera del rango. Si se configura, debe ser al menos
15 y múltiplo de 15: la primera infracción observada inicia una ventana persistente y
la alerta se crea cuando una evaluación posterior sigue fuera del rango y ya transcurrió
esa duración. No cambia la frecuencia del scheduler ni constituye un monitoreo continuo
entre evaluaciones. Volver al rango, editar, deshabilitar o eliminar el umbral reinicia
la ventana. En el PUT, `duration_minutes: null` explícito elimina la duración anterior
y un cuerpo sin el campo la conserva (un cliente que no lo envía no la borra). La ventana
persiste ante reinicios, se mantiene separada para cada curso de un umbral global y
pertenece a la organización del umbral (V168).

Límites de la medición:
- **Margen de 1 minuto.** La duración se da por cumplida cuando falta menos de un minuto
  (`AlertBreachTracker.OBSERVATION_TOLERANCE`). Dos corridas del cron de 15 minutos
  pueden llegar a un mismo curso unos segundos antes de los 15 minutos; sin el margen, la
  alerta se correría una corrida entera. Una evaluación manual puede dispararla, como
  mucho, un minuto antes de la duración.
- **Los huecos no cortan la ventana.** Solo la cortan una medición dentro del rango o un
  cambio del umbral. Una corrida que no mide (métrica sin dato o muestra insuficiente) o un
  período sin evaluaciones, por ejemplo con el servicio caído, no la reinician: la
  siguiente medición fuera del rango cuenta desde la primera infracción observada.
- **Cada PUT reinicia las ventanas**, aunque no cambie nada o solo cambie `enabled`.

**`AlertIndicator`**: `FAILURE_RATE`, `INACTIVITY_DAYS`, `HIGH_RISK_STUDENTS_RATE`, `DROPOUT_RATE`,
`CSAT_SATISFACTION`, `CSAT_DETRACTORS`.
**`ManualAlertRequestDto`**: `course_id`, `title` (≤ 120), `message` (≤ 450), `recipients`
(`ALL_COURSE`/`SELECTED`), `student_ids[]` (solo con `SELECTED`).

## Headers relevantes

| Header | Cuándo | Quién lo manda |
|---|---|---|
| `Idempotency-Key` | `PUT /parameters/{key}`, `PUT /git-integrations/organization-repository`, `POST /alerts/manual`, `POST /llm/golden-set/runs` (opcional) | Cliente |
| `X-User-Id` | Todas las rutas privadas | Gateway (el servicio lo lee para auditoría) |
| `traceparent`, `X-Request-Id` | Todas | Gateway |

## Contrato de error

Formato único `application/problem+json` (RFC 9457) con `type`, `title`, `status`, `detail`,
`instance`, `code`, `params`, `errors[]`, `timestamp`, `error` y `message`.

Códigos HTTP usados: `400`, `401`, `403`, `404`, `405`, `406`, `409`, `410`, `413`, `415`, `422`,
`429`, `500`, `502`, `503`, `504`.

Los códigos de dominio (`code`) salen de `BackofficeErrorCode`:
`BACKOFFICE_PARAMETER_NOT_FOUND`, `BACKOFFICE_PARAMETER_VALUE_OUT_OF_RANGE`,
`BACKOFFICE_ALERT_THRESHOLD_DUPLICATE`, `BACKOFFICE_EXPORT_EXPIRED`, `CAPABILITY_MISMATCH`, etc.
El catálogo completo está en
`src/main/java/ar/edu/utn/frc/tup/p4/common/exceptions/BackofficeErrorCode.java`.

## OpenAPI

- UI: `/swagger-ui.html`
- JSON: `/v3/api-docs`
- Escaneo: `ar.edu.utn.frc.tup.p4`; actuator oculto; sin server por defecto en prod.
