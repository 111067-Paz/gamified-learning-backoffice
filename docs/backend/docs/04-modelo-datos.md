# 04 — Modelo de datos

> Estado real al 23/10/2026 (`b59b61eb`): **42 migraciones Flyway** (`V1`..`V48`, con números
> salteados) y **27 tablas** repartidas en dos esquemas.

## Convenciones

- **Flyway** es la única fuente del esquema; `ddl-auto=validate` no crea ni modifica nada.
- Migraciones **aditivas**: una migración aplicada no se edita; se agrega una nueva.
- Los seeds usan `ON CONFLICT DO NOTHING` para no pisotear valores que un ADMIN ya cambió.
- Cada parámetro sembrado deja su fila en `global_parameter_history` en la misma migración.
- Nombres de tabla y columna en `snake_case`; identificadores de parámetros `PAR-XX` y de sistema
  `SYS-XX`.
- Fechas en UTC (`TIMESTAMP WITH TIME ZONE` en las tablas nuevas; las históricas usan
  `TIMESTAMP WITHOUT TIME ZONE`).
- Bajas lógicas con `deleted_at` donde aplica (por ejemplo `alert_threshold`); no hay hard delete
  de datos de producción.

## Esquema `administration` (12 tablas)

| Tabla | Para qué | Columnas clave |
|---|---|---|
| `global_parameter` | Valor actual de cada parámetro | `param_key` (único), `value` JSONB, `version`, `status`, `value_type`, `parameter_type`, `consumers`, `updated_by`, `updated_at` |
| `global_parameter_history` | Historial inmutable por versión | `param_key`, `value`, `version`, `reason`, `updated_by`, `updated_at` |
| `parameter_definition` | Catálogo dinámico de parámetros | `param_key` (PK), `owner_microservice`, `parameter_type`, `value_type`, `validation_rules` JSONB, `default_value` JSONB, `status`, `origin` (`MANUAL`/`DECLARED`), `created_by` |
| `parameter_capability` | Parámetros que un tema declara poder leer | `owner_microservice`, `param_key`, `readiness` (`READY`/`PLANNED`), `status` (`OFFERED`/`DEPRECATED`), `drift`, `catalog_version` |
| `parameter_catalog_producer` | Productor del catálogo por tema | `owner_microservice`, `producer` |
| `parameter_catalog_snapshot` | Último catálogo aceptado y rechazos | `owner_microservice` (PK), `catalog_version`, `rejected` JSONB |
| `system_setting` | Parámetros de sistema SYS-01..07 | `setting_key` (PK), `value` TEXT, `value_type` (`TEXT`/`JSON`), `version`, `updated_by` |
| `outbox_message` | Transactional Outbox | `id`, `aggregate_type`, `aggregate_id`, `param_key` (partition key), `event_type`, `payload`, `status`, `created_at`, `published_at`, `next_attempt_at`, `attempts`, `request_id`, `traceparent` |
| `idempotency_key` | Respuesta cacheada por `Idempotency-Key` | `id` (PK), `param_key`, `response_body`, `created_at` |
| `git_integration` | Repositorio Git por organización (GitHub App) | `organization_id` (UNIQUE), `installation_id` (UNIQUE), `provider`, `organization` (login GitHub), `api_base_url`, `enabled`, `status`, `version` |
| `git_installation_flow` | Flujo OAuth de instalación activo | `organization_id` (NOT NULL), `state_hash`, `return_path`, `expires_at`, `consumed_at`, `installation_id` |
| `git_integration_idempotency` | Idempotencia del `PUT` de configuración | `(organization_id, id)` (PK), `request_hash`, `created_at` |
| `git_integration_legacy`, `git_installation_flow_legacy`, `git_integration_idempotency_legacy` | Archivo intacto previo a V157 | columnas originales, sin tenant inventado ni `consumed_at` fabricado |

## Esquema `reporting` (15 tablas)

| Tabla | Para qué | Columnas clave |
|---|---|---|
| `source_contract` | Acuerdo de lectura por tema | `source_team` (PK), `source_name`, `topic`, `mechanism`, `event_types`, `contract_status`, `contract_version` |
| `ingested_event` | Sobre crudo de cada evento aceptado | `event_id`, `source_team`, `topic`, `event_type`, `producer`, `occurred_at`, `received_at`, `payload` JSONB, `scope` |
| `ingestion_counter` | Contadores por fuente para frescura | `source_team` (PK), `events_processed`, `duplicates_discarded`, `dead_lettered`, `last_event_at` |
| `processed_event` | Deduplicación por consumidor | `consumer`, `event_id`, `event_type`, `source_topic`, `aggregate_key`, `event_version`, `processed_at` (único por consumidor + evento) |
| `cohort_roster` | Padrón por curso | `course_id`, `student_id`, `enrolled_at`, `source` (único `course_id + student_id`) |
| `student_activity_summary` | Read model por alumno | `course_id`, `student_id`, `last_activity_at`, `attempts`, `passed`, `failed`, `challenges_passed`, `challenges_failed`, `lives_exhausted`, `risk_level`, `risk_factors`, `risk_computed_at`, `previous_risk_level` |
| `student_challenge_outcome` | Resultado por desafío | `course_id`, `student_id`, `challenge_id`, `status`, `decided_at` |
| `projection_checkpoint` | Posición de la proyección | `projector` (PK), `last_received_at`, `last_event_row_id`, `updated_at` |
| `report_template` | Plantillas de reportes dinámicos | `id` BIGSERIAL, `owner_id`, `name`, `course_id`, `config` JSONB, `is_favorite` |
| `survey_summary` | Agregado CSAT por curso y dimensión | `course_id`, `dimension`, `one_star`..`five_stars`, `abstentions`, `survey_closed` |
| `alert_threshold` | Umbral configurable por indicador | `indicator`, `course_id` (null = global), `min_value`, `max_value`, `enabled`, `duration_minutes`, `deleted_at` |
| `alert` | Alerta disparada | `threshold_id`, `indicator`, `course_id`, `current_value`, `status`, `triggered_at`, `resolved_at`, `details`, `notified_at`, `notified_by`, `dispatched_notices_count` |
| `manual_alert` | Alerta manual de un docente | `course_id`, `title`, `message`, `recipients`, `notices_count`, `created_by`, `idempotency_key`, `request_hash` |
| `notice_dispatch` | Aviso individual enviado a un alumno | `id`, `idempotency_key`, `course_id`, `student_id`, `reason`, `requested_by`, `created_at` |
| `export_job` | Exportación asíncrona | `id`, `requester_id`, `requester_role`, `course_id`, `export_type`, `format`, `status`, `filters` JSONB, `report_definition` JSONB, `file_content` BYTEA, `file_name`, `download_url`, `expires_at`, `error_message` |

### RLS en `reporting`

`V20`, `V30` y `V46` habilitan `ENABLE` **y** `FORCE ROW LEVEL SECURITY` en las tablas de
reportes. Cada transacción fija `app.current_course`; ADMIN usa `ALL`. Requiere que la aplicación
se conecte con un rol sin `SUPERUSER` ni `BYPASSRLS` (por defecto `backoffice_rls`).

## Catálogo de parámetros (semilla)

Se siembran **25 parámetros**: PAR-01..20, PAR-22, PAR-23, PAR-24, PAR-26 y PAR-27. **PAR-21 está
suspendido** y **PAR-25 está reservado** (no sembrados).

| Clave | Nombre | Valor de referencia | Consumidores |
|---|---|---|---|
| PAR-01 | XP base por dificultad | `{"easy":100,"medium":250,"hard":500}` | T03 |
| PAR-02 | XP de desafíos personalizados | `{"low":10,"medium":20,"high":30}` | T03 |
| PAR-03 | Monedas por desafío | `{"mandatory":100,"optional":50}` | T03, T09 |
| PAR-04 | Variación por calidad y tiempo | `15` | T03 |
| PAR-05 | Bonus/penalidad por uso de IA | `20` | T03, T07 |
| PAR-06 | Precio de una vida | `300` | T09 |
| PAR-07 | Precio de equipamiento | `{"avatarBorder":150,"badgeGlow":300,"titleColor":500}` | T09 |
| PAR-08 | XP por defecto para desbloqueo | `500` | T02 |
| PAR-09 | Curva de niveles | curva del PRD (niveles 1..5) | T10 |
| PAR-10 | Muestreo de auditoría de IA | `10` | T07 |
| PAR-11 | Umbral anti-fuga | `70` | T03 |
| PAR-12 | Vidas iniciales y máximo | `{"initial_lives":3,"max_lives":3}` | T08 |
| PAR-13 | Máximo de reintentos | `3` | T03 |
| PAR-14 | Tolerancia de calibración | `{"average":5,"dimension":10}` | T07 |
| PAR-15 | Recalibración periódica | `"mensual"` | T07 |
| PAR-16 | Retención académica | `5` (años) | T01 |
| PAR-17 | Preaviso de retención | `90` (días) | T01 |
| PAR-18 | Mínimo de respuestas para encuesta | `5` | T02 |
| PAR-19 | Penalidad por entrega tardía | `30` | T05 |
| PAR-20 | Ventana de gracia para entrega tardía | `48` (horas) | T05 |
| PAR-22 | Límite diario de desafíos IA | `3` | T07 |
| PAR-23 | Frescura máxima de lectura | `15` (minutos) | T12 |
| PAR-24 | Timeout de sesión | `30` (minutos) | T01 |
| PAR-26 | Dominios de mail institucional | Default global `[]` (sin restricción, desde V166); cada organización recibe sus dominios por `ORGANIZATION_CREATED` o SYS-06 | T01 |
| PAR-27 | Máximo de dispositivos de confianza | `5` (0 desactiva) | T01 |

> `PAR-12` usa claves `snake_case` desde `V31`; `PAR-14` usa `average` (no `promedio`) desde `V24`.

## Catálogo de sistema (SYS)

| Clave | Qué configura | Tipo | Valor de referencia |
|---|---|---|---|
| SYS-01 | Idioma predeterminado | TEXT | `es` |
| SYS-02 | Zona horaria oficial (IANA) | TEXT | `America/Argentina/Cordoba` |
| SYS-03 | Formato de fecha y hora | TEXT | `dd/MM/yyyy HH:mm` |
| SYS-04 | Locale numérico | TEXT | `es-AR` |
| SYS-05 | Límites del período de reportes | JSON | `{"min_days":7,"default_days":30,"max_days":180}` |
| SYS-06 | Dominios institucionales por organización | JSON (array) | Sin default; sin override equivale a `[]` |
| SYS-07 | Logotipo institucional | JSON | `null` o data URL (SVG/PNG/WebP ≤ 512 KiB) |

`V166` conserva la definición de plataforma de PAR-26 para su validación, admite `[]` y deja su
fila de `global_parameter` en `[]` con una versión nueva y su historial (sin borrado físico). `ORGANIZATION_CREATED` crea el override en
`administration.organization_parameter` con su historial en `organization_parameter_history`;
la ausencia de fila también se resuelve como `[]`. Las definiciones nuevas de cada organización
se guardan aparte en `administration.organization_parameter_definition`, con clave única por
`(organization_id, param_key)`. Su valor actual y auditoría usan las tablas existentes de
`organization_parameter` y `organization_parameter_history`, filtradas por organización.

Una definición `org.*` solo puede ser `COURSE`; Backoffice le asigna owner `T12_BACKOFFICE`.
Courses puede validar la clave con `POST /api/backoffice/parameters/{key}/validate` y guardar su
override de cohorte en su propio mecanismo. Las capacidades declaradas por micros aceptan alcance
`ORGANIZATION` cuando `scope` se omite; `PLATFORM` no admite una definición tenant.

## Migraciones relevantes

| Versión | Aporte |
|---|---|
| V1–V8 | Outbox, parámetros, historial, idempotencia y metadatos del registro |
| V14–V15 | `source_contract`, `ingested_event`, `ingestion_counter` |
| V18–V23 | Topics canónicos, read model de cohorte, RLS, plantillas, encuestas y alertas |
| V24–V30 | Alineación con Skill Hub, export jobs, checkpoints, resultados por desafío y regla de tasas |
| V31–V34 | `PAR-12` snake_case, curva de niveles, enteros, dominios institucionales |
| V35–V38 | Definiciones dinámicas, SYS-01..05, alertas con duración y `notice_dispatch` |
| V39–V42 | Integración Git, flujo de instalación, SYS-06 |
| V43–V48 | PAR-27, SYS-07, formatos/tipos de exportación, alertas manuales, capacidades de catálogo y filtros de exportación |
| V156 | `export_job.report_definition`: definición (con el período resuelto) de un export `DYNAMIC_METRICS` |
| V157 | Integración Git por organización; archivo legacy y clave compuesta de idempotencia |
| V162 | Encuestas: participación (`eligible_students`, `submissions`) en `survey_summary` y `survey_nps_summary` por curso y organización, solo conteos (HU13) |
| V166 | Definiciones de parámetros por organización; el default global de PAR-26 pasa a `[]` (versión nueva) |
| V167 | Clasifica el alcance: PAR-10/11/23/24/27 quedan `PLATFORM`, el resto de los PAR `ORGANIZATION` |
| V168 | Ventanas persistentes de infracción para la duración sostenida de alertas, por organización (H-10) |
| V169 | `administration.shedlock`: lock de ShedLock de las tareas programadas (outbox, proyección, alertas, exportaciones). Tabla de servicio, sin organización ni RLS |
| V170 | Contrato de Cursos (T02) acordado en `reporting.source_contract` (AGREED, `v1`): habilita las métricas de encuesta del constructor dinámico |
| V171 | Contrato de Teóricos (T04) acordado en `reporting.source_contract` (REST, AGREED, `v1`): resumen por cohorte que lee el front; sin eventos ni métricas del constructor |

`reporting.alert_breach` (V168, H-10 / Taiga #13202) conserva la primera observación
fuera del rango por `threshold_id` y `course_id`. `breach_since` y
`threshold_updated_at` son instantes UTC. La restricción única incluye el curso nulo
(plataforma) y la FK elimina ventanas de umbrales eliminados físicamente; el borrado
lógico las elimina desde el servicio. Cada ventana lleva el `organization_id` de su
umbral, sin default ni backfill, y la tabla usa RLS forzada con la misma política de
organización y curso/`ALL` que las alertas. El evaluador escribe con el usuario de la
aplicación; `backoffice_rls` solo tiene `SELECT`, como el resto de `reporting`. No
contiene respuestas individuales ni identifica alumnos. Un cambio de configuración o
una recuperación del indicador elimina la ventana; no se recalcula tiempo histórico.

## Reglas de datos que no se negocian

1. Un parámetro nunca se actualiza sin dejar historial y sin publicar el evento por outbox.
2. La versión de un parámetro solo crece; las migraciones que cambian un valor agregan una versión
   nueva con su motivo.
3. Los contadores de ingesta nunca se recalculan desde cero en producción; se incrementan.
4. El read model se puede reconstruir desde `ingested_event` + `projection_checkpoint`.
5. Los datos de encuestas se guardan **agregados**: nunca se reconstruye autor ↔ respuesta.
6. Los jobs de exportación vencidos se eliminan por scheduler; la descarga vencida responde `410`.

## Prerrequisito de actualización desde V56 (PR305)

V150 agrega `organization_id NOT NULL` sin backfill a nueve tablas de reporting: una base poblada
no puede migrarse sin mapping externo autorizado y procedimiento de backfill aprobado. No modificar
la migración histórica ni inventar organizaciones. El smoke de upgrade cubre solo reporting vacío;
ver [alcance y verificación](../../Revision/port-release-2.1.0-to-develop.md).
