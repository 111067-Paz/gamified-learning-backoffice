# 11 — Épicas e historias (diseño por épica)

> Diseño por **épica**, no por tarea. Cada épica describe objetivo, alcance **implementado**,
> historias, contratos y dependencias. El detalle de planificación y el estado por historia están
> en `10-planificacion.md`; las tareas con horas, en `docs/sprint03/`. Los endpoints concretos,
> en `05-endpoints.md`.

---

## EP-01 · Parámetros Globales (T-A · `administration`)

**Objetivo.** Centralizar, versionar y gobernar los parámetros de la plataforma, con cambios solo
hacia adelante y propagación confiable a los consumidores.

**Implementado.**

- `administration.global_parameter` + `global_parameter_history`: cada cambio crea una versión
  nueva; nunca se recalcula historia.
- `Idempotency-Key` sobre `administration.idempotency_key` para que un reintento del cliente no
  duplique el cambio.
- Transactional Outbox: la entidad, el historial, el evento de dominio y la auditoría se escriben
  en la misma transacción.
- Publisher con partición por `param_key`, 5 reintentos, backoff exponencial 2 s→120 s y
  `<topic>.DLT`.
- Lectura pública vía Gateway (`/api/backoffice/parameters`) y alias legacy
  `/api/administration/parameters/**`.

**Historias.** US-01 (modificación y versionado) · US-02 (propagación outbox + Kafka).

**Contratos.** `GLOBAL_CONFIGURATION_CHANGED` y `PARAMETER_CHANGED` (ver `08-eventos-kafka.md`).
El envelope es el de seis campos y `event_version=1`.

**Dependencias.** T03/T05/T07/T08/T09/T10 como lectores · T01 para auditoría · T11 para topics.

---

## EP-02 · Administración de la Plataforma (T-A · `administration`)

**Objetivo.** Fijar el borde de seguridad del microservicio y dejar rastro auditable de toda
acción administrativa.

**Implementado.**

- `GatewayAuthenticationFilter`: el Gateway autentica y el Backoffice **solo autoriza**. Toma
  `X-Principal-Type`, `X-User-Id`, `X-User-Roles` (`ADMIN`, `GESTOR`, `PROFESSOR`, `STUDENT`) y
  el rol de servicio `MS` con scopes en `X-Service-Scopes`.
- Autorización por endpoint con `SecurityExpressions` y `@PreAuthorize`; el alcance global `ALL`
  se deriva del rol `ADMIN` en el servidor, no viaja en headers.
- `ErrorApiSecurityHandler` responde 401/403 ya en la cadena de filtros, con el mismo contrato de
  error que el resto del API.
- Auditoría administrativa: `AdministrativeAuditPublisher` escribe en el outbox un evento
  `PARAMETER_CHANGED` / `SYSTEM_SETTING_CHANGED` hacia `identity.audit.events`, con actor, rol,
  target, valores anterior y nuevo sanitizados.
- `GET /api/backoffice/audit` con filtros por tipo de evento y entidad, y DTO enriquecido
  (`entity_type`, `summary_label`, `old_value`, `new_value`) para el diff visual.
- SYS-08: favicon institucional nullable, sembrado en V53.
- Integración GitHub por organización (issue #199): `git_integration`, `git_installation_flow` y
  `git_integration_idempotency`, con callback público, `state` de TTL corto y archivo legacy intacto
  (V157). Antes fue global (V39); la verificación por Prácticos (V54) y el dispatcher del callback
  compartido hacia Cursos (#281) pertenecen a esa etapa.

**Historias.** US-03 (borde de seguridad e identidades) · HU de auditoría (SL-04) · git
integration (#199).

**Contratos.** Headers del Gateway (v3) · `identity.audit.events` · GitHub App (slug, callback,
secreto en Vault).

**Dependencias.** T01 (Gateway, JWKS, servicio de token) · T11 (topic de auditoría).

> La **gestión de cuentas y roles vive en T01**. Este repo no crea usuarios, no revoca
> administradores y no tiene rol `AUDITOR`: auditar es potestad de `ADMIN`.

---

## EP-03 · Modelos LLM y Golden Set (T-A · `administration`)

**Objetivo.** Gobernar qué proveedor y modelo usa la evaluación, y que un modelo esté calibrado
antes de habilitarse. **El Backoffice nunca invoca un LLM.**

**Implementado.**

- Catálogo de proveedores con credenciales enmascaradas (`sk-****`) y prueba de conexión.
- Catálogo de modelos con estados (`PENDING → APPROVED → ACTIVE/STANDBY`) y **un solo modelo
  activo** por función.
- Perfiles y corridas de calibración: el Backoffice administra el perfil, dispara la corrida en
  T07 y consume el resultado; la ejecución del golden set y el scoring son de T07.
- Tolerancia de calibración con PAR-14 (`{"average": 5, "dimension": 10}`) y PAR-13.
- Cliente de T07 (`app.integration.t07.enabled`, apagado por defecto) con un scope por grupo de
  rutas: golden set, calibración institucional, asignación de modelos y plantillas de rúbrica.
- Ingesta de `llm.events` limitada a `SCORE_CALCULATED` y `SCORE_DEFERRED`.

**Historias.** US-04 (proveedores) · US-05 (modelos y conmutación) · US-06 (golden set) · US-07
(deriva).

**Estado por historia.**

- US-04 y US-05: entregadas.
- US-06: entregada **del lado Backoffice** (administración y despacho); la ejecución es de T07.
- US-07: **no implementada acá**. El monitoreo de deriva del modelo pertenece a T07; el
  Backoffice solo consume los eventos de scoring.

**Contratos.** Rutas `/api/llm/admin/**` de T07 (C1) · `llm.events` · alertas por T11.

**Dependencias.** T07 (evaluación) · T11 (notificaciones) · proveedores externos · cátedra
(golden set de referencia).

---

## EP-04 · Contratos de Lectura e Ingesta (T-B · `reporting`)

**Objetivo.** Recibir, deduplicar y controlar la frescura de los datos de los demás temas.

**Implementado.**

- Un consumidor por fuente: `challenges.events`, `courses.events`, `accounting.events`,
  `roadmap.events` y `llm.events`, más el catálogo declarado en los topics de dominio
  (`PARAMETER_CATALOG_DECLARED`, contratos-kafka v11).
- Deduplicación por `(event_id, consumer)` en `reporting.processed_event`.
- Sobre crudo en `reporting.ingested_event` + contadores en `reporting.ingestion_counter`.
- `reporting.source_contract`: estado y mecanismo por tema, expuesto en
  `GET /api/backoffice/reports/contracts`.
- Frescura con umbral **PAR-23** (15 min): último evento, procesados, duplicados, DLT, minutos
  sin eventos y `health_status` (`HEALTHY`/`DEGRADED`/`STALE`).
- DLT de consumo con `DeadLetterPublisher` y motivo; un evento salteado no se reintenta.
- Flags por fuente (`ingestion.sources.*`, `reporting.projection.t02-roster-enabled`,
  `reporting.ingestion.t02-survey-enabled`) para encender cada integración cuando cierra su
  contrato.

**Historias.** US-08 (ingesta) · US-10 (contratos y frescura) · SL-05 (monitoreo de ingesta).

**Contratos.** Topics por tema y esquema de eventos · contrato C3 con T02 · contrato C5 con T05.

**Dependencias.** T02/T03/T05/T07/T08/T10 (productores) · T11 (topics y DLT).

> La ingesta **no ordena por versión**: cada evento es un hecho independiente. El orden por
> versión solo aplica a los parámetros.

---

## EP-05 · Analítica, Reportes y Panel (T-B · `reporting`)

**Objetivo.** Mostrar métricas y reportes con privacidad, aislamiento por curso y capacidad de
exportación.

**Implementado.**

- Read model: `cohort_roster`, `student_activity_summary`, `student_challenge_outcome`,
  `survey_summary`, `projection_checkpoint`, `student_lives_balance` (V51).
- Proyección cada 60 s desde `ingested_event`, por lotes, con checkpoint y tolerancia a fallos.
- Riesgo por alumno (`VERDE`/`AMARILLO`/`ROJO`) con refresco periódico; la transición a RED emite
  `STUDENT_AT_HIGH_RISK` por el outbox.
- Panel docente (`/reports/courses/{courseId}/teacher`) con **RLS** por `course_id`: `ReportScopeResolver`
  aplica `app.current_course` y el rol `backoffice_rls` en cada transacción.
- Pertenencia docente contra T02 detrás de `reporting.access.t02-membership-enabled`; apagado,
  fail-closed: `PROFESSOR` recibe 403 y `ADMIN` lee todo.
- PAR-12 efectivo por cohorte desde T02 detrás de `reporting.access.t02-course-config-enabled`,
  con fallback al global.
- `current_lives` por alumno en el panel de curso: eventos de T08 y siembra REST en segundo
  plano, con flags independientes; `null` sin dato y sin limitar al máximo actual de PAR-12.
- Resumen global ADMIN en `/reports/platform/overview`: riesgo, actividad, aprobación y alertas,
  con estados de disponibilidad, muestra mínima PAR-18 y sin identidades.
- Reportes dinámicos: plantillas (`report_template`), ejecución (`ReportRunController`) y
  métricas (`ReportMetricController`), con período mínimo y resolución de fechas.
- CSAT anónimo: con menos de 5 respuestas el backend responde `INSUFFICIENT_SAMPLE` y suprime
  promedios; no se oculta solo en el frontend.
- Alertas: umbrales (`alert_threshold`), alertas calculadas (`alert`), alertas manuales
  (`manual_alert`) y evaluador cada 15 minutos (`ALERT_EVALUATOR_CRON`). Paginación en servidor
  y baja lógica de alertas de monitoreo (V56). La ventana sostenida de `duration_minutes` se
  aplica con `alert_breach` (#303, V168); la frecuencia del scheduler no la reemplaza.
- Avisos manuales: `notice_dispatch` con `idempotency_key` propia y evento
  `MANUAL_STUDENT_NOTICE_REQUESTED`.
- Exportación asíncrona: `export_job`, workers con pool propio, descarga autenticada y
  `EXPORT_READY` hacia T11.

**Historias.** US-09 (exportación) · US-11 (read model y riesgo) · US-12 (panel docente con RLS)
· US-13 (CSAT) · US-14 (alertas) · US-15 (reportes dinámicos) · HU24 (vidas/XP/riesgo) · SL-07
(notificar).

**Contratos.** T02 (pertenencia y configuración de cohorte) · T11 (`notifications.events`) ·
RLS por `app.current_course` · PAR-23 (frescura) · PAR-12 (vidas).

**Dependencias.** EP-04 (datos) · T02 · T08 (saldo de vidas) · T11.

---

## Reglas transversales

1. **Multitenancy:** curso-cohorte como unidad de aislamiento, aplicada con RLS en `reporting`.
   `ALL` es un valor derivado del rol `ADMIN`, nunca un curso real.
2. **Privacidad:** sin rankings de alumnos, sin exponer UUID crudos en pantallas, CSAT suprimido
   con muestra chica.
3. **No retroactividad:** un cambio de parámetro aplica hacia adelante; no reescribe historia.
4. **Un solo dueño por dato:** el Backoffice es dueño de parámetros y gobernanza; los dominios
   operativos (usuarios, cursos, desafíos, economía) son de sus temas.

Ver también: `02-arquitectura.md` (multitenancy y RLS), `12-riesgo-read-model.md` (límites del
read model) y `13-calibracion-par14-veredicto.md` (caso de calibración).

## Evolución posterior al corte

Después del corte del 27/10 se integraron en `develop`: edición integral y baja lógica de
parámetros (#288), aislamiento por organización y permisos `backoffice.*` (#292), panel docente de
la plataforma (#290), monitor de ingesta por período (#294, V155), tope del 100% en umbrales (#295),
filtro por estado en parámetros de curso (#296), export de métricas dinámicas con los datos reales
de la corrida (#297, V156), integración Git por organización (#299, V157) y el port de la
estabilización 2.1.0 (#305). Entre el 31/10 y el 02/11 se sumaron los estados de KPIs, NPS y
participación de encuestas (#307, V162), los parámetros por organización (#311), la ingesta de
roadmap.events (#312), el aviso por organización (#301), los reintentos y el lock por réplica
(#302), la duración sostenida de umbrales (#303) y las métricas de encuesta del constructor
dinámico (#324). Las PR #232 y #243 se cerraron sin mergear. Ver
[avances y pendientes](14-avances-y-pendientes.md) para el corte histórico y las dependencias, y
[04](04-modelo-datos.md) / [05](05-endpoints.md) para el estado vigente.
