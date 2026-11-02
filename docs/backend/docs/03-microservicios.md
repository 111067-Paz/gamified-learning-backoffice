# 03 — Módulos internos (bounded contexts)

> El diseño original hablaba de "2 microservicios". La implementación es **un solo servicio**
> (`backoffice-service`) con **dos esquemas** y dos bounded contexts internos. Este documento
> reemplaza esa noción y describe los módulos reales.

## Por qué un servicio y no dos

- Un único ciclo de despliegue, una única configuración y un único contrato con el Gateway.
- La separación se mantiene a nivel de **esquema**, **paquete** y **responsabilidad**: reporting
  nunca escribe en `administration` y viceversa.
- Las transacciones que cruzan ambos contextos son excepcionales y explícitas (por ejemplo, un
  export registra el job en `reporting` y publica la notificación por el outbox de
  `administration`).

## Mapa de módulos

| Módulo | Paquete | Esquema | Responsabilidad |
|---|---|---|---|
| Administración de parámetros | `administration` | `administration` | Registro PAR, definiciones dinámicas, capacidades, defaults por curso, historial |
| Sistema y gobernanza | `administration` | `administration` | SYS-01..08, repositorio Git por organización, auditoría administrativa |
| Gobernanza LLM | `administration.controllers.llm`, `administration.services.llm` | `administration` (solo estado local mínimo) | Fachada ADMIN sobre T07: credenciales, modelos, golden set y calibración |
| Ingesta | `reporting.consumers`, `reporting.services.ingestion` | `reporting` | Consumir topics de otros temas, deduplicar, guardar sobre y contadores |
| Read model y riesgo | `reporting.services.projection`, `reporting.services.risk` | `reporting` | Proyectar eventos, calcular semáforo y refrescar riesgo |
| Reportes dinámicos | `reporting.services.dynamic`, `reporting.controllers` | `reporting` | Catálogo de métricas, ejecución, plantillas y filtros |
| Exportaciones | `reporting.services.impl` (`AsyncReportExportProcessor`) | `reporting` | Generar CSV/PDF/XLSX, almacenar, expirar y notificar |
| Alertas | `reporting.controllers`, `reporting.services.impl` | `reporting` | Umbrales, evaluación programada, alertas manuales y notificación |
| KPIs y panel | `reporting.services.kpi`, `reporting.services.panel` | `reporting` | CSAT por curso/plataforma y panel docente con RLS |
| Transversal | `common`, `configs`, `controllers` | — | Errores, seguridad, Kafka, Eureka, OpenAPI, reloj, ping |

## 1. Administración de parámetros

**Controllers**

- `ParameterController`: `GET /parameters`, `GET /parameters/{key}`, `PUT /parameters/{key}`,
  `GET /parameters/{key}/history`.
- `ParameterDefinitionController`: `POST /parameters`, `GET /parameters/definitions`,
  `GET /parameters/definitions/{key}`, `GET /parameters/capabilities?owner=T0X`.
- `CourseParameterController`: `GET /parameters/course-defaults`,
  `GET /parameters/course-defaults/{key}`, `POST /parameters/{key}/validate`.

**Entidades y tablas**

- `global_parameter` (valor actual y versión), `global_parameter_history` (cada cambio).
- `parameter_definition` (catálogo dinámico), `parameter_capability` (qué puede leer cada tema).

**Reglas**

- Los cambios son **hacia adelante**: nunca recalculan historial.
- Cada cambio escribe historial + outbox + auditoría en la misma transacción.
- `PUT` exige `Idempotency-Key`; la respuesta original se devuelve ante un reintento.
- La validación depende del tipo y de las reglas declaradas en la definición (estrategias por
  tipo: entero, decimal, booleano, string, JSON, lista, etc.).

## 2. Sistema y gobernanza

**Controllers**

- `SystemSettingController`: `GET /system-settings`, `PUT /system-settings/{key}`.
- `GitIntegrationController`: `POST /git-integrations/organization-repository/installations`,
  `GET` y `PUT /git-integrations/organization-repository`,
  `GET /git-integrations/organization-repository/resolved?organization_id=`.
- `GitIntegrationCallbackController`: `GET /api/backoffice/public/git-integrations/github/callback`
  (anónimo, validado por `state`).
- `AdministrativeAuditController`: `GET /audit` (solo ADMIN).

**Tablas**

- `system_setting` (SYS-01..08).
- `git_integration` (una por organización), `git_installation_flow` (activa, por organización) y
  `git_integration_idempotency` (PK compuesta por organización y key). Las tablas
  `*_legacy` conservan la historia previa sin atribuirle un tenant.
- La auditoría se materializa desde `global_parameter_history` y `parameter_definition`, y se
  publica a `identity.audit.events`.

**Reglas**

- SYS-05 define los límites de período de los reportes (min/default/max en días).
- SYS-06 son los dominios institucionales permitidos (array).
- SYS-07 es el logotipo institucional (data URL o `null`).
- SYS-08 es el favicon institucional (SVG/PNG/ICO/WebP en base64, hasta 512 KiB, o `null`).
- PAR-26 no se lista en el catálogo general; se edita mediante SYS-06 y sigue accesible por clave.
- El flujo de instalación de GitHub usa `state` con TTL (`app.git-integration.state-ttl=15m`),
  un flujo pendiente por organización y una tabla de idempotencia con clave compuesta.

## 3. Gobernanza LLM

**Controllers** (todos ADMIN, bajo `/llm`)

- `LlmProviderController`: `GET /providers`, `GET/POST /provider-credentials`,
  `DELETE /provider-credentials/{id}`, `POST /provider-credentials/{id}/discover-models`,
  `POST /provider-credentials/{id}/test-model`.
- `LlmModelController`: `GET /models`, `GET /models/active`, `POST /models`,
  `POST /models/{id}/activate`, `DELETE /models/{id}`.
- `LlmCalibrationRunController`: `GET/POST /golden-set/runs`, `GET /golden-set/runs/{runId}`.
- `LlmCalibrationProfileController`: `GET /golden-set/profile`.
- `LlmActiveCalibrationController`: `GET /models/active/calibration`.

**Integración**

- Cliente HTTP hacia T07 (`app.integration.t07.*`) con un token de servicio por grupo de scopes:
  `llm.golden-set.manage`, `llm.institutional-calibration.manage`,
  `llm.model-assignment.manage`, `llm.rubric-template.manage`.
- Con `app.integration.t07.enabled=false` responden los stubs `Default*`; los endpoints siguen
  funcionando para desarrollo y tests.
- El Backoffice **no persiste** secretos de proveedores ni resultados de calibración: T07 es la
  fuente de verdad. Solo conserva estado local mínimo de credenciales/modelos cuando corresponde.

## 4. Ingesta

**Consumidores**

| Consumidor | Topic | Qué guarda |
|---|---|---|
| `ChallengeEventConsumer` | `challenges.events` | Intentos y resultados de desafíos |
| `CourseEventConsumer` | `courses.events` | Padrón y encuestas (según contrato C3) |
| `EconomyTransactionConsumer` | `accounting.events` | Eventos económicos y proyección de vidas (flag T08) |
| `LlmEventConsumer` | `llm.events` | Solo `SCORE_CALCULATED` y `SCORE_DEFERRED` |
| `RoadmapEventConsumer` | `roadmap.events` | Progreso, promoción y abandono (flag T10) |
| `ParameterCatalogConsumer` | topics de dominio | Catálogo `PARAMETER_CATALOG_DECLARED` |
| `ReferenceConfigConsumer` | `administration.events` | Invalidación de caché local de configuración |

**Tablas**

- `ingested_event` (sobre crudo), `ingestion_counter` (métricas por fuente),
  `processed_event` (deduplicación), `source_contract` (estado del acuerdo).

**Reglas**

- Deduplicación por `event_id` + nombre de consumidor.
- Un evento malformado o con `event_version` no soportada va al DLT; no bloquea la partición.
- Los flags `ingestion.sources.t0X.enabled` permiten activar fuentes sin desplegar código.
- La proyección al read model corre cada 60 s y es idempotente vía `projection_checkpoint`.

## 5. Read model, riesgo y panel

- `cohort_roster`: padrón por curso.
- `student_activity_summary`: actividad, contadores, `risk_level`, factores y transición previa.
- `student_challenge_outcome`: resultado por desafío (aprobado/reprobado/en curso).
- `projection_checkpoint`: posición de la proyección.
- `student_lives_balance` (V51): saldo actual por curso/alumno, alimentado por eventos de T08 y
  siembra REST en segundo plano; no reemplaza el contador histórico `lives_exhausted`.
- El cálculo de riesgo es puro (sin Spring) y configurable por `reporting.risk.*`.
- `GET /reports/courses/{courseId}/teacher` devuelve alumnos, distribución, tasa de aprobación,
  configuración de vidas, `current_lives` nullable por alumno y frescura.
- `PlatformOverviewController` / `PlatformOverviewService`: resumen global agregado para ADMIN
  en `/reports/platform/overview`. El panel docente de toda la organización (PR #290) es otro
  endpoint: `/reports/platform/teacher`, vía `PlatformTeacherPanelController`.
- Detalle de la regla: [`12-riesgo-read-model.md`](12-riesgo-read-model.md).

## 6. Reportes, exportaciones y alertas

- Catálogo **cerrado** de métricas (`ReportMetric`) con fuente y disponibilidad; nunca se aceptan
  expresiones libres.
- `report_template` guarda configuración, curso y favorito por usuario.
- `export_job` guarda tipo, formato, filtros, estado, vencimiento y error tipado.
- `alert_threshold` y `alert` cubren umbrales y alertas; `notice_dispatch` registra los avisos
  enviados a alumnos. V56 agrega `alert.deleted_at`; la baja oculta la alerta de consultas y
  evaluación operativa, sin borrar su historia. La duración sostenida del umbral se aplica
  con `alert_breach` (#303, V168); la issue #282 sigue abierta en GitHub.
- `survey_summary` alimenta CSAT; `report_template` y `export_job` se limitan por RLS.

## 7. Transversal

- `common.exceptions.BackofficeErrorCode`: catálogo de códigos de error.
- `configs.GatewayAuthenticationFilter`: traduce headers del Gateway a `SecurityContext`.
- `configs.security.SecurityExpressions`: expresiones reutilizables de autorización.
- `controllers.GlobalExceptionHandler`: `ProblemDetail` RFC 9457.
- `common.integration`: token de servicio, reintentos idempotentes y propagación de request ID.
