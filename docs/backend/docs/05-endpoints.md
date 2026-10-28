# 05 — Endpoints y autorización

> Inventario real al 27/10/2026 (`303c837a`): **28 controladores** y **71 operaciones**, incluyendo
> `PingController` y `/ping` (27 y 70 sin ping; los alias legacy no se cuentan de nuevo).
> La fuente siempre actualizada es `/v3/api-docs` y
> `/swagger-ui.html`.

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
| `PARAMETER_READERS` | ADMIN/PROFESSOR, o `MS` con `backoffice.parameters.read` (o el legacy `SCOPE_READ_PARAMS`) |
| `GIT_GLOBAL_REPOSITORY_READER` | ADMIN, o `MS` con `backoffice.git.global-repository.read` |
| `SETTINGS_READERS` | `isAuthenticated()`: cualquier persona o servicio autenticado; sin scope específico |

Roles reconocidos por el filtro: `ADMIN`, `GESTOR`, `PROFESSOR`, `STUDENT`; `MS` solo para tokens
de servicio. `PROFESOR` y `ALUMNO` **no** son roles válidos: el contrato es `PROFESSOR`/`STUDENT`.

Rutas anónimas: `/ping`, `/api/backoffice/public/**`, `/actuator/health*`,
`/actuator/info`, `/v3/api-docs*` y `/swagger-ui*`.

## Resumen por grupo

| Grupo | Base | Operaciones | Rol mínimo |
|---|---|---:|---|
| Parámetros | `/parameters` | 11 | Lectura: `PARAMETER_READERS`; escritura: `ADMIN` |
| Sistema | `/system-settings` | 2 | Lectura: autenticado; escritura: `ADMIN` |
| Git global | `/git-integrations/global-repository` | 4 + callback | `ADMIN`; resolución con scope |
| Auditoría | `/audit` | 1 | `ADMIN` |
| LLM | `/llm/**` | 16 | `ADMIN` |
| Contratos y frescura | `/reports/contracts`, `/reports/health/freshness`, `/reports/ingestion/events` | 3 | `ADMIN` |
| Reportes dinámicos | `/reports/metrics`, `/reports/run`, `/reports/templates` | 7 | `ADMIN_OR_PROFESSOR` |
| Exportaciones | `/reports/exports` | 3 | `ADMIN_OR_PROFESSOR` |
| Panel, KPIs y resumen global | `/reports/courses/{courseId}/teacher`, `/reports/courses/{courseId}/kpis`, `/reports/platform`, `/reports/platform/overview` | 4 | `ADMIN_OR_PROFESSOR` / `ADMIN` |
| Exportación de KPIs | `/reports/courses/{courseId}/kpis/export`, `/reports/platform/kpis/export` | 2 | `ADMIN_OR_PROFESSOR` / `ADMIN` |
| Alertas | `/reports/alerts`, `/reports/alerts/manual`, `/reports/alert-thresholds` | 16 | `ADMIN_OR_PROFESSOR` / `ADMIN` |
| Ping | `/ping` | 1 | Público |

## Parámetros

Base: `/api/backoffice/parameters` (alias `/api/administration/parameters`).

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| GET | `/parameters` | `PARAMETER_READERS` | — | `List<ParameterResponseDto>` | 200 |
| GET | `/parameters/{key}` | `PARAMETER_READERS` | `key` (ej. `PAR-13`) | `ParameterResponseDto` | 200 / 404 |
| PUT | `/parameters/{key}` | `ADMIN` | `UpdateParameterRequestDto` + `Idempotency-Key` | `ParameterResponseDto` | 200 / 400 / 404 / 409 / 422 |
| GET | `/parameters/{key}/history` | `ADMIN` | — | `List<ParameterHistoryResponseDto>` | 200 |
| POST | `/parameters` | `ADMIN` | `ParameterDefinitionRequestDto` | `ParameterDefinitionResponseDto` | 201 / 400 / 409 |
| GET | `/parameters/definitions` | `PARAMETER_READERS` | — | `List<ParameterDefinitionResponseDto>` | 200 |
| GET | `/parameters/definitions/{key}` | `PARAMETER_READERS` | — | `ParameterDefinitionResponseDto` | 200 / 404 |
| GET | `/parameters/capabilities?owner=T0X` | `PARAMETER_READERS` | `owner` obligatorio | `ParameterCatalogResponseDto` | 200 / 400 |
| GET | `/parameters/course-defaults` | `PARAMETER_READERS` | — | `List<CourseParameterDefaultDto>` | 200 |
| GET | `/parameters/course-defaults/{key}` | `PARAMETER_READERS` | — | `CourseParameterDefaultDto` | 200 / 404 |
| POST | `/parameters/{key}/validate` | `PARAMETER_READERS` | `ValidateParameterRequestDto` (body opcional) | `ValidationResult` | 200 |

`GET /parameters` omite PAR-26 (se administra desde SYS-06). La lectura/escritura por clave,
el historial y las definiciones se conservan. El owner canónico de T08 es `T08_ACCOUNTING`.
La edición de nombre/descripción y `DELETE /parameters/{key}` siguen en la PR #288, sin merge.

**`UpdateParameterRequestDto`**: `value` (obligatorio, JSON libre) y `reason` (opcional, ≤ 500).
**`ParameterResponseDto`**: `key`, `name`, `description`, `value`, `version`, `status`, `value_type`,
`consumers`, `parameter_type`, `updated_at`, `owner_microservice`, `origin`, `readiness`,
`dynamic`, `drift`.
**`ParameterDefinitionRequestDto`**: `param_key`, `name`, `description`, `owner_microservice`
(`T01_USERS`…`T12_BACKOFFICE`), `parameter_type` (`COURSE`/`SYSTEM`), `value_type`
(`INTEGER`/`DECIMAL`/`BOOLEAN`/`STRING`/`OBJECT`/`ARRAY`), `validation_rules`, `default_value`.
**`ValidationResult`**: `valid`, `errors[]` (`field`, `code`, `params`, `message`), `global_version`.

## Sistema

| Método | Path | Rol | Request | Response |
|---|---|---|---|---|
| GET | `/system-settings` | Cualquier identidad autenticada, sin scope específico | — | `List<SystemSettingResponseDto>` (`key`, `value`, `version`) |
| PUT | `/system-settings/{key}` | `ADMIN` | `UpdateSystemSettingRequestDto` (`value` libre) | `SystemSettingResponseDto` |

`SYS-07` acepta `null` para borrar el logo. `SYS-08` acepta `null` o una data URL base64 de
SVG/PNG/ICO/WebP de hasta 512 KiB para el favicon. Las reglas viven en `SystemSettingRules`.

## Git global

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| POST | `/git-integrations/global-repository/installations` | `ADMIN` | Body opcional, ignorado en runtime y documentado en OpenAPI: `{}` o `StartInstallationRequestDto` (`organization` legacy, deprecado) | `StartInstallationResponseDto` (`authorization_url`, `expires_at`) | 201 / 409 / 503 |
| GET | `/git-integrations/global-repository` | `ADMIN` | — | `GitIntegrationResponseDto` | 200 / 404 |
| PUT | `/git-integrations/global-repository` | `ADMIN` | `UpdateGitIntegrationRequestDto` (`enabled`) + `Idempotency-Key` | `GitIntegrationResponseDto` | 200 / 409 |
| GET | `/git-integrations/global-repository/resolved` | `GIT_GLOBAL_REPOSITORY_READER` | — | `ResolvedGitIntegrationDto` | 200 / 404 |
| GET | `/api/backoffice/public/git-integrations/github/callback` | público | `installation_id`, `setup_action`, `state` | redirect `302` a `frontend-return-url` con `result`; sin URL de retorno: `204` cancelación, `200` éxito | 302 / 204 / 200 / 400 / 409 |

> **Git global:** el `POST /installations` ya no recibe `organization`; el campo legacy del body está deprecado, se ignora y no determina el vínculo. La organización canónica sale de la verificación contra Practical Challenges. El callback vincula el `installation_id` al `state` antes de la llamada remota, permite reintentar el mismo id, rechaza uno distinto y conserva el switch `enabled` al reinstalar. Sin `frontend-return-url`, una cancelación válida responde `204` sin cuerpo y una instalación completada responde `200`. Los rechazos terminales del verificador son `400/404/422` (target no organización); `401/403` de autenticación M2M, los `5xx`/timeout/rate limit y la respuesta inconsistente del verificador son transitorios. La verificación saliente requiere el scope `practical-challenge.github.installation.verify` para `backoffice-service`; su grant debe comprobarse en plataforma y no se infiere del catálogo local.

**Callback compartido (#281):** si el `state` no pertenece a Backoffice y existe
`GIT_COURSE_CALLBACK_URL`, responde `302` a ese destino con `state` y, cuando llegan,
`installation_id`/`setup_action`. No consume ni valida el estado de Cursos; Cursos lo valida.
Un estado propio, incluso vencido, sigue el flujo local. Sin destino configurado se conserva
el tratamiento local anterior. El destino sale de configuración del servidor.

## Auditoría

| Método | Path | Rol | Query | Response |
|---|---|---|---|---|
| GET | `/audit` | `ADMIN` | `resource`, `actorId`, `eventType` (repetible), `from`, `to`, `limit` (1..100, 50), `offset` (≥ 0) | `AuditPageDto` (`items`, `total`, `next_offset`) |

Cada `AuditEntryDto`: `event_id`, `event_type`, `occurred_at`, `correlation_id`, `actor_id`, `role`,
`source`, `payload`, `entity_type`, `entity_key`, `summary_label`, `old_value`, `new_value`.

## Gobernanza LLM

Base: `/api/backoffice/llm`, todo `ADMIN`.

### Proveedores y credenciales

| Método | Path | Request | Response | Éxito |
|---|---|---|---|---|
| GET | `/llm/providers` | — | `List<ProviderSummaryDto>` | 200 |
| GET | `/llm/provider-credentials` | — | `List<ProviderCredentialSummaryDto>` | 200 |
| POST | `/llm/provider-credentials` | `CreateProviderCredentialRequestDto` (`provider_key`, `display_name`, `configuration`, `secrets`) | `ProviderCredentialSummaryDto` + `Location` | 201 |
| DELETE | `/llm/provider-credentials/{credentialId}` | — | — | 204 |
| POST | `/llm/provider-credentials/{credentialId}/discover-models` | — | `List<DiscoveredModelDto>` | 200 |
| POST | `/llm/provider-credentials/{credentialId}/test-model` | `TestModelRequestDto` (`model_id`, `slot`) | `TestModelResponseDto` | 200 |

### Modelos

| Método | Path | Request | Response | Éxito |
|---|---|---|---|---|
| GET | `/llm/models` | — | `List<LlmModelDto>` | 200 |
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
| GET | `/llm/golden-set/runs` | — | `List<objeto>` de T07 | 200 |
| POST | `/llm/golden-set/runs` | `Idempotency-Key` opcional | objeto de T07 | 202 |
| GET | `/llm/golden-set/runs/{runId}` | `runId` UUID | objeto de T07 | 200 / 404 |

Los cuerpos se retransmiten tal como los devuelve T07: sus claves **no** se normalizan a
`snake_case` porque no hay DTO local.

## Contratos, frescura e ingesta

| Método | Path | Rol | Query | Response |
|---|---|---|---|---|
| GET | `/reports/contracts` | `ADMIN` | — | `List<ReadContractResponseDto>` |
| GET | `/reports/health/freshness` | `ADMIN` | — | `List<SourceIngestionStatsDto>` |
| GET | `/reports/ingestion/events` | `ADMIN` | `sourceTeam`, `limit` (1..200, 50) | `List<IngestedEventDto>` |

`SourceIngestionStatsDto`: `source_team`, `last_event_at`, `events_processed`,
`duplicates_discarded`, `dead_lettered`, `stale`, `minutes_since_last_event`,
`threshold_minutes`, `events_last_hour`, `error_ratio`, `health_status`
(`HEALTHY`/`DEGRADED`/`STALE`).

`ReadContractResponseDto`: `source_team`, `source_name`, `topic`, `mechanism`, `event_types`,
`contract_status`, `contract_version`, `freshness`, `last_event_at`, `events_processed`,
`duplicates_discarded`, `dead_lettered`, `minutes_since_last_event`, `threshold_minutes`.

## Reportes dinámicos

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| GET | `/reports/metrics` | `ADMIN_OR_PROFESSOR` | — | `List<ReportMetricInfoDto>` | 200 |
| POST | `/reports/run` | `ADMIN_OR_PROFESSOR` | `ReportRunRequestDto` | `ReportRunResponseDto` | 200 / 400 / 422 |
| GET | `/reports/templates` | `ADMIN_OR_PROFESSOR` | — | `List<ReportTemplateDto>` | 200 |
| POST | `/reports/templates` | `ADMIN_OR_PROFESSOR` | `ReportTemplateDto` | `ReportTemplateDto` + `Location` | 201 |
| PUT | `/reports/templates/{id}` | `ADMIN_OR_PROFESSOR` | `ReportTemplateDto` | `ReportTemplateDto` | 200 |
| DELETE | `/reports/templates/{id}` | `ADMIN_OR_PROFESSOR` | — | — | 204 |
| PATCH | `/reports/templates/{id}/favorite` | `ADMIN_OR_PROFESSOR` | `ReportTemplateFavoriteRequestDto` (`favorite`) | `ReportTemplateDto` | 200 |

**`ReportRunRequestDto`**: `template_id`, `config` (`ReportConfigDto`), `page` (≥ 0), `size` (1..100,
50).
**`ReportConfigDto`**: `course_id`, `metrics[]`, `group_by[]`, `risk_levels[]`, `from`, `to`.
**`ReportRunResponseDto`**: `metrics`, `group_by`, `rows[]`, `unavailable_metrics`, `page`, `size`,
`total_elements`, `freshness`.

`ReportPeriodResolver` lee min/default/max de SYS-05 en cada pedido (#264). Si el setting no
es válido, `SystemSettingService` usa 7/30/180; si el servicio no existe o falla la lectura, el
último respaldo es `reporting.dynamic.*`. Los errores de período son `422` y exponen el límite
real en `params`.

Catálogo cerrado de métricas: `ACTIVE_STUDENTS`, `WEEKLY_ACTIVITY`, `RESOLUTION_PACE`,
`APPROVAL_RATE`, `FAILURE_RATE`, `AVG_RESOLUTION_TIME`, `AI_TUTOR_USAGE`, `XP_EARNED`,
`RISK_DISTRIBUTION`, `CSAT_SATISFIED_PCT`, `CSAT_DETRACTOR_PCT`, `SURVEY_RESPONSES`,
`SURVEY_ABSTENTIONS`, `PROMOTION_RATE`, `DROPOUT_RATE`, `LATE_SUBMISSIONS`.
Cada una informa `availability`: `AVAILABLE`, `AWAITING_CONTRACT` o `NOT_PROVIDED`.

## Exportaciones

| Método | Path | Rol | Request | Response | Éxito |
|---|---|---|---|---|---|
| POST | `/reports/exports` | `ADMIN_OR_PROFESSOR` | `ExportRequestDto` | `ExportJobResponseDto` | 202 |
| GET | `/reports/exports/{id}` | `ADMIN_OR_PROFESSOR` | — | `ExportJobResponseDto` | 200 / 404 |
| GET | `/reports/exports/{id}/download` | `ADMIN_OR_PROFESSOR` | — | bytes + `Content-Disposition` | 200 / 404 / 409 / 410 |

**`ExportRequestDto`**: `export_type`, `format`, `course_id`, `filters` (`AuditExportFiltersDto`).
**`ExportType`**: `COHORT_SUMMARY`, `TEACHER_PANEL`, `DYNAMIC_METRICS`, `PARAMETERS_AUDIT`,
`AI_CONSUMPTION_METRICS`, `STUDENTS_AT_RISK`.
**`ExportFormat`**: `CSV`, `PDF`, `XLSX`.
**`ExportStatus`**: `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `EXPIRED`.

## Panel y KPIs

| Método | Path | Rol | Query | Response |
|---|---|---|---|---|
| GET | `/reports/courses/{courseId}/teacher` | `ADMIN_OR_PROFESSOR` | — | `TeacherPanelResponseDto` |
| GET | `/reports/courses/{courseId}/kpis` | `ADMIN_OR_PROFESSOR` | — | `CsatKpiDto` |
| GET | `/reports/platform` | `ADMIN` | — | `List<CsatKpiDto>` |
| GET | `/reports/platform/overview` | `ADMIN` | — | `PlatformOverviewDto` |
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
identidades ni IDs/nombres de curso. `/reports/platform` conserva CSAT; el panel docente de
plataforma (`/reports/platform/teacher`) sigue pendiente en #290.

`CsatKpiDto`: `course_id`, `distribution`, `responses`, `abstentions`, `satisfied_pct`,
`detractor_pct`, `insufficient_sample`, `available_after_course_close`, `freshness`.

## Alertas

| Método | Path | Rol | Request / Query | Response | Éxito |
|---|---|---|---|---|---|
| GET | `/reports/alerts` | `ADMIN_OR_PROFESSOR` | `status` (`ACTIVE`/`RESOLVED`), `courseId` | `List<AlertResponseDto>` | 200 |
| GET | `/reports/alerts/paged` | `ADMIN_OR_PROFESSOR` | `page`, `size` (1–100, default 20), `status`, `courseId` | `AlertPageDto<AlertResponseDto>` | 200 / 400 |
| GET | `/reports/alerts/page` | `ADMIN` | `page`, `size` (1–100, default 10), `status`, `courseId`, `platform`, `q`, `indicators`, `courses`, `globalMatch` | `AlertPageDto<AlertResponseDto>` | 200 / 400 |
| GET | `/reports/alerts/manual/page` | `ADMIN` | `page`, `size`, `courseId` | `AlertPageDto<ManualAlertResponseDto>` | 200 / 400 |
| GET | `/reports/alerts/summary` | `ADMIN` | — | `AlertSummaryDto` (`active_alerts`, `manual_alerts`) | 200 |
| POST | `/reports/alerts/evaluate` | `ADMIN` | — | `List<AlertResponseDto>` | 200 |
| POST | `/reports/alerts/{id}/resolve` | `ADMIN` | — | `AlertResponseDto` | 200 |
| POST | `/reports/alerts/{id}/notify` | `ADMIN_OR_PROFESSOR` | `AlertNotificationRequestDto` (`student_ids[]`, `reason` ≤ 450) | `AlertResponseDto` | 200 |
| DELETE | `/reports/alerts/{id}` | `ADMIN` | UUID `id`; no body | Sin cuerpo; `ProblemDetail` en errores | 204 / 400 / 401 / 403 / 404 |
| POST | `/reports/alerts/manual` | `ADMIN_OR_PROFESSOR` | `ManualAlertRequestDto` + `Idempotency-Key` | `ManualAlertResponseDto` | 201 (200 si replay) |
| GET | `/reports/alerts/manual` | `ADMIN_OR_PROFESSOR` | `courseId` | `List<ManualAlertResponseDto>` | 200 |
| POST | `/reports/alert-thresholds` | `ADMIN` | `AlertThresholdRequestDto` | `AlertThresholdResponseDto` | 201 |
| GET | `/reports/alert-thresholds` | `ADMIN` | `courseId` | `List<AlertThresholdResponseDto>` | 200 |
| GET | `/reports/alert-thresholds/{id}` | `ADMIN` | — | `AlertThresholdResponseDto` | 200 / 404 |
| PUT | `/reports/alert-thresholds/{id}` | `ADMIN` | `AlertThresholdRequestDto` | `AlertThresholdResponseDto` | 200 |
| DELETE | `/reports/alert-thresholds/{id}` | `ADMIN` | — | — | 204 |

**Rutas paginadas (25/10, #276):** `/page` pertenece al historial administrativo usado por
el panel FE. La consulta con alcance `ADMIN_OR_PROFESSOR` se publica en `/paged`; un docente
debe indicar un curso propio y nunca obtiene alcance global. Ambas rutas responden también
bajo `/api/reports/alerts`. No registrar dos métodos para el mismo GET/path: la autorización
de método no distingue mappings y Spring no puede iniciar el contexto. Si un consumidor de
la consulta docente usaba `/page`, debe migrar a `/paged`; las listas sin paginar no cambian.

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

**Duración sostenida pendiente (#282, H-10):** `duration_minutes` se valida y guarda, pero el
motor todavía no espera una ventana de infracción antes de disparar. El scheduler de 15 minutos
no implementa esa espera.

**`AlertThresholdRequestDto`**: `indicator`, `course_id` (null = global), `min_value`, `max_value`,
`enabled`, `duration_minutes`.
**`AlertIndicator`**: `FAILURE_RATE`, `INACTIVITY_DAYS`, `HIGH_RISK_STUDENTS_RATE`, `DROPOUT_RATE`,
`CSAT_SATISFACTION`, `CSAT_DETRACTORS`.
**`ManualAlertRequestDto`**: `course_id`, `title` (≤ 120), `message` (≤ 450), `recipients`
(`ALL_COURSE`/`SELECTED`), `student_ids[]` (solo con `SELECTED`).

## Headers relevantes

| Header | Cuándo | Quién lo manda |
|---|---|---|
| `Idempotency-Key` | `PUT /parameters/{key}`, `PUT /git-integrations/...`, `POST /alerts/manual`, `POST /llm/golden-set/runs` (opcional) | Cliente |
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
