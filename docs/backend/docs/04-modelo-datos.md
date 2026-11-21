# 04 — Modelo de datos

> Estado real de `develop` al 02/11/2026 (`cc5c1dfb`): **63 migraciones Flyway** (`V1`..`V8`,
> `V14`..`V15`, `V17`..`V48`, `V50`..`V56`, `V150`, `V151`, `V153`..`V157`, `V162`, `V164` y
> `V166`..`V170`) y **41 tablas** en dos esquemas (20 en `administration` y 21 en `reporting`),
> contando las 3 `*_legacy` de V157. El corte histórico del 27/10 (`303c837a`, 49 migraciones y 28
> tablas) se conserva en [14](14-avances-y-pendientes.md).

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

## Esquema `administration` (20 tablas)

| Tabla | Para qué | Columnas clave |
|---|---|---|
| `global_parameter` | Valor actual de cada parámetro | `param_key` (único), `value` JSONB, `version`, `status`, `value_type`, `parameter_type`, `consumers`, `updated_by`, `updated_at` |
| `global_parameter_history` | Historial inmutable por versión | `param_key`, `value`, `version`, `reason`, `updated_by`, `updated_at` |
| `parameter_definition` | Catálogo dinámico de parámetros | `param_key` (PK), `owner_microservice`, `parameter_type`, `value_type`, `validation_rules` JSONB, `default_value` JSONB, `status`, `origin` (`MANUAL`/`DECLARED`), `scope` (`PLATFORM`/`ORGANIZATION`, V166), `created_by` |
| `parameter_capability` | Parámetros que un tema declara poder leer | `owner_microservice`, `param_key`, `readiness` (`READY`/`PLANNED`), `status` (`OFFERED`/`DEPRECATED`), `scope` (`PLATFORM`/`ORGANIZATION`, V166), `drift`, `catalog_version` |
| `parameter_catalog_producer` | Productor del catálogo por tema | `owner_microservice`, `producer` |
| `parameter_catalog_snapshot` | Último catálogo aceptado y rechazos | `owner_microservice` (PK), `catalog_version`, `rejected` JSONB |
| `system_setting` | Parámetros de sistema SYS-01..08 | `setting_key` (PK), `value` TEXT, `value_type` (`TEXT`/`JSON`), `version`, `updated_by` |
| `outbox_message` | Transactional Outbox | `id`, `aggregate_type`, `aggregate_id`, `param_key` (partition key), `event_type`, `payload`, `status`, `created_at`, `published_at`, `next_attempt_at`, `attempts`, `request_id`, `traceparent` |
| `idempotency_key` | Respuesta cacheada por `Idempotency-Key` | `id` (PK), `param_key`, `response_body`, `created_at` |
| `git_integration` | Repositorio Git por organización (GitHub App) | `organization_id` (UNIQUE), `installation_id` (UNIQUE), `provider`, `organization` (login GitHub), `api_base_url`, `enabled`, `status`, `version` |
| `git_installation_flow` | Flujo OAuth de instalación activo | `organization_id` (NOT NULL), `state_hash`, `return_path`, `expires_at`, `consumed_at`, `installation_id` |
| `git_integration_idempotency` | Idempotencia del `PUT` de configuración | `(organization_id, id)` (PK), `request_hash`, `created_at` |
| `git_integration_legacy`, `git_installation_flow_legacy`, `git_integration_idempotency_legacy` | Archivo intacto previo a V157 | columnas originales, sin tenant inventado ni `consumed_at` fabricado |
| `organization_parameter` | Override de un parámetro por organización (V151) | `id`, `organization_id`, `param_key` (FK a `global_parameter`), `value` JSONB, `version`; único `(organization_id, param_key)` |
| `organization_parameter_history` | Historial inmutable de los overrides (V151) | `organization_id`, `param_key`, `value`, `version`, `reason`, `updated_by`; único `(organization_id, param_key, version)` |
| `organization_system_setting` | Override de un SYS por organización (V151) | `organization_id`, `setting_key` (FK a `system_setting`), `value` TEXT, `version`; único `(organization_id, setting_key)` |
| `organization_parameter_definition` | Definición de un parámetro propio de una organización (V166) | `id`, `organization_id`, `param_key`, `name`, `owner_microservice`, `parameter_type` (`COURSE`/`SYSTEM`), `value_type`, `validation_rules` JSONB, `default_value` JSONB, `status` (`ACTIVE`/`DEPRECATED`), `origin`; único `(organization_id, param_key)` |
| `shedlock` | Lock de las tareas programadas entre réplicas (V169) | `name` (PK), `lock_until`, `locked_at`, `locked_by` |

`global_parameter` y `system_setting` quedan como **catálogo y default de plataforma**: una
organización cambia su valor en las tablas `organization_*` y nunca escribe sobre el catálogo
compartido. `outbox_message` ganó `organization_id` (V150) para llevar el tenant al evento.

## Esquema `reporting` (21 tablas)

| Tabla | Para qué | Columnas clave |
|---|---|---|
| `source_contract` | Acuerdo de lectura por tema | `source_team` (PK), `source_name`, `topic`, `mechanism`, `event_types`, `contract_status`, `contract_version` |
| `ingested_event` | Sobre crudo de cada evento aceptado | `event_id`, `source_team`, `topic`, `event_type`, `producer`, `occurred_at`, `received_at`, `payload` JSONB, `scope` |
| `ingestion_counter` | Contadores por fuente para frescura | `source_team` (PK), `events_processed`, `duplicates_discarded`, `dead_lettered`, `last_event_at` |
| `processed_event` | Deduplicación por consumidor | `consumer`, `event_id`, `event_type`, `source_topic`, `aggregate_key`, `event_version`, `processed_at` (único por consumidor + evento) |
| `cohort_roster` | Padrón por curso | `course_id`, `student_id`, `enrolled_at`, `source` (único `course_id + student_id`) |
| `student_activity_summary` | Read model por alumno | `course_id`, `student_id`, `last_activity_at`, `attempts`, `passed`, `failed`, `challenges_passed`, `challenges_failed`, `lives_exhausted`, `risk_level`, `risk_factors`, `risk_computed_at`, `previous_risk_level` |
| `student_lives_balance` | Saldo actual de vidas desde T08, con RLS por curso | PK (`course_id`, `student_id`), `current_lives` nullable, `source` (`EVENT`/`SEED`/`NO_ACCOUNT`/`LOOKUP_FAILED`), `as_of`, `last_event_id`, `updated_at` |
| `student_challenge_outcome` | Resultado por desafío | `course_id`, `student_id`, `challenge_id`, `status`, `decided_at` |
| `projection_checkpoint` | Posición de la proyección | `projector` (PK), `last_received_at`, `last_event_row_id`, `updated_at` |
| `report_template` | Plantillas de reportes dinámicos | `id` BIGSERIAL, `owner_id`, `name`, `course_id`, `config` JSONB, `is_favorite` |
| `survey_summary` | Agregado CSAT por curso y dimensión | `course_id`, `dimension`, `one_star`..`five_stars`, `abstentions`, `survey_closed`, `eligible_students` y `submissions` (nulos, V162) |
| `survey_nps_summary` | Agregado NPS por curso y organización (V162), solo conteos | PK `(organization_id, course_id)`, `score_1`..`score_10` |
| `alert_threshold` | Umbral configurable por indicador | `indicator`, `course_id` (null = global), `min_value`, `max_value`, `enabled`, `duration_minutes`, `deleted_at` |
| `alert` | Alerta disparada | `threshold_id`, `indicator`, `course_id`, `current_value`, `status`, `triggered_at`, `resolved_at`, `details`, `notified_at`, `notified_by`, `dispatched_notices_count`, `deleted_at` |
| `manual_alert` | Alerta manual de un docente | `course_id`, `title`, `message`, `recipients`, `notices_count`, `created_by`, `idempotency_key`, `request_hash` |
| `alert_breach` | Primera observación de un umbral fuera de rango, para la duración sostenida (V168) | `id`, `organization_id`, `threshold_id` (FK con `ON DELETE CASCADE`), `course_id` (nulo = plataforma), `breach_since`, `threshold_updated_at`; único `(threshold_id, course_id)` |
| `notice_dispatch` | Aviso individual enviado a un alumno | `id`, `organization_id` (V164), `idempotency_key` (único por organización), `course_id`, `student_id`, `reason`, `requested_by`, `created_at` |
| `export_job` | Exportación asíncrona | `id`, `requester_id`, `requester_role`, `course_id`, `export_type`, `format`, `status`, `filters` JSONB, `report_definition` JSONB, `file_content` BYTEA, `file_name`, `download_url`, `expires_at`, `error_message` |
| `course_organization` | Qué organización es dueña de cada curso (V150, V181) | `course_id` (PK), `organization_id`, `registered_at`, `invalidated_at` e `invalidation_reason` (V181: ambos nulos o ambos con valor; índice parcial por organización sobre las filas no invalidadas) |
| `organization_status` | Estado de la organización según Identity (V150) | `organization_id` (PK), `status` (`ACTIVE`/`SUSPENDED`), `event_timestamp` |
| `ingestion_failure` | Un registro por fallo de ingesta, sin payload (V155) | `source_team`, `topic`, `kafka_partition`, `kafka_offset`, `event_id`, `organization_id` (nullable), `stage` (`ENVELOPE`/`PAYLOAD`/`PROCESSING`), `reason_code`, `dead_lettered`, `attempts`, `status` (`FAILED`/`RECOVERED`), `failed_at`, `recovered_at` |

V150 agrega `organization_id UUID NOT NULL`, sin default ni backfill, a `ingested_event`,
`cohort_roster`, `student_activity_summary`, `student_challenge_outcome`, `survey_summary`,
`alert_threshold`, `alert`, `report_template` y `export_job`; V154 hace lo mismo con `manual_alert`.
`processed_event` lo admite nulo solo para `PARAMETER_CATALOG_DECLARED`, porque el catálogo es de
plataforma. V164 hace lo mismo con `notice_dispatch` (`organization_id UUID NOT NULL`, sin default ni
backfill) y cambia su clave de idempotencia a `(organization_id, idempotency_key)`. Las demás tablas
de `reporting` no cambiaron en estas migraciones.

### RLS en `reporting`

`V20`, `V30`, `V46`, `V51`, `V150`, `V154`, `V162` (`survey_nps_summary`) y `V168` (`alert_breach`)
habilitan `ENABLE` **y** `FORCE ROW LEVEL SECURITY` en las tablas de reportes. Cada transacción fija `app.current_organization` (el UUID de la
organización o `SYSTEM` para procesos de plataforma) y `app.current_course` (un curso o `ALL`). Las
políticas por curso se reemplazaron por políticas por organización y curso; `report_template` y
`export_job` filtran solo por organización. Requiere que la aplicación se conecte con un rol sin
`SUPERUSER` ni `BYPASSRLS` (por defecto `backoffice_rls`). V153 le otorga a ese rol `SELECT` sobre
`organization_parameter_history`; con un rol propio (`reporting.access.rls-role`) el grant se
aplica a mano o falla el export `PARAMETERS_AUDIT`.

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
| PAR-16 | Retención académica | `5` (años) | T01, T08 |
| PAR-17 | Preaviso de retención | `90` (días) | T01, T08 |
| PAR-18 | Mínimo de respuestas para encuesta | `5` | T02 |
| PAR-19 | Penalidad por entrega tardía | `30` | T05 |
| PAR-20 | Ventana de gracia para entrega tardía | `48` (horas) | T05 |
| PAR-22 | Límite diario de desafíos IA | `3` | T07 |
| PAR-23 | Frescura máxima de lectura | `15` (minutos) | T12 |
| PAR-24 | Timeout de sesión | `30` (minutos) | T01 |
| PAR-26 | Dominios de mail institucional | Default global `[]` (sin restricción, desde V166); cada organización recibe sus dominios por `ORGANIZATION_CREATED` o SYS-06 | T01 |
| PAR-27 | Máximo de dispositivos de confianza | `5` (0 desactiva) | T01 |

> Los 25 parámetros siguen sembrados; `GET /parameters` omite PAR-26 y devuelve 24 de semilla.
> PAR-26 conserva lectura/escritura por clave e historial como respaldo de SYS-06. V55 migra el
> owner de T08 de `T08_BANK` a `T08_ACCOUNTING`, preservando los producers autorizados.
> PAR-09 acepta 1..10 niveles consecutivos; el primero exige 0 XP (RF-NIV-04).
>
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
| SYS-08 | Favicon institucional | JSON | `null` o data URL base64 (SVG/PNG/ICO/WebP ≤ 512 KiB) |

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
| V50 | Agrega T08 a consumidores de PAR-16 y PAR-17 |
| V51 | `student_lives_balance`, restricciones y RLS para vidas actuales |
| V52 | Autoriza también `market-service` como producer del catálogo de T09 |
| V53 | Siembra SYS-08 (favicon institucional) |
| V54 | Vincula y verifica la instalación Git global (etapa previa a V157) |
| V55 | Migra owner `T08_BANK` a `T08_ACCOUNTING` sin perder producers |
| V56 | Baja lógica de alertas; unicidad activa solo sobre filas no eliminadas |
| V150 | Alcance por organización en reporting: `organization_id`, `course_organization`, `organization_status`, RLS por organización y curso |
| V151 | Overrides por organización: `organization_parameter`, su historial y `organization_system_setting` |
| V153 | `SELECT` de `backoffice_rls` sobre `organization_parameter_history` (export `PARAMETERS_AUDIT`) |
| V154 | `manual_alert.organization_id` y política por organización y curso |
| V155 | `reporting.ingestion_failure` para el monitor de ingesta por período |
| V156 | `export_job.report_definition`: definición (con el período resuelto) de un export `DYNAMIC_METRICS` |
| V157 | Integración Git por organización; archivo legacy y clave compuesta de idempotencia |
| V162 | Encuestas: participación (`eligible_students`, `submissions`) en `survey_summary` y `survey_nps_summary` por curso y organización, solo conteos (HU13) |
| V164 | `notice_dispatch.organization_id` (NOT NULL, sin backfill) y clave de idempotencia por organización |
| V166 | Definiciones de parámetros por organización; el default global de PAR-26 pasa a `[]` (versión nueva) |
| V167 | Clasifica el alcance: PAR-10/11/23/24/27 quedan `PLATFORM`, el resto de los PAR `ORGANIZATION` |
| V168 | Ventanas persistentes de infracción para la duración sostenida de alertas, por organización (H-10) |
| V169 | `administration.shedlock`: lock de ShedLock de las tareas programadas (outbox, proyección, alertas, exportaciones). Tabla de servicio, sin organización ni RLS |
| V170 | Contrato de Cursos (T02) acordado en `reporting.source_contract` (AGREED, `v1`): habilita las métricas de encuesta del constructor dinámico |
| V171 | Contrato de Teóricos (T04) acordado en `reporting.source_contract` (REST, AGREED, `v1`): resumen por cohorte que lee el front; sin eventos ni métricas del constructor |
| V172 | Estado académico final de las cohortes archivadas (`COURSE_COHORT_ARCHIVED`, tpi-course#289): una fila por cohorte, solo conteos; alimenta las tasas de promoción y abandono |
| V173 | `export_job.language` (`es` por defecto, `en` o `pt`): idioma de los textos del PDF y del Excel |
| V174 | Resumen de intentos por curso de Prácticos (T05): solo conteos; alimenta la métrica de entregas tardías |
| V175 | `manual_alert.deleted_at`: baja lógica de alertas manuales |
| V176 | Tipo de exportación `ORGANIZATION_SUMMARY` en `export_job`: resumen de una organización para el administrador de plataforma |
| V177 | Siembra SYS-09 (tipo de gráfico predeterminado) en `administration.system_setting` |
| V178 | `administration.audit_entry`: auditoría administrativa por organización |
| V179 | Backfill de `audit_entry` desde el historial existente, con enmascarado de datos secretos |
| V180 | Backfill de `audit_entry` con los hechos de gobernanza de cursos (T02) que se conservaron; no infiere historia ni nombres |
| V181 | `course_organization.invalidated_at` e `invalidation_reason` con su restricción, e índice parcial de las asociaciones vigentes. Solo esquema |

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

`V49` y `V152` no existen en el árbol: la migración de vidas se integró como V51 y la `V152` que
la PR #292 mencionaba como migración aditiva no figura en `develop`. Tampoco existen `V158`..`V161`,
`V163` ni `V165`. Hay PR que renumeraron su migración antes de integrarse (#301 pasó de V160 a
V164, #302 quedó en V169 y #303 en V168); V159, V163 y V165 simplemente no figuran en el árbol. La
siguiente versión libre es `V171`, salvo que una PR abierta la reserve. Esta lista describe archivos versionados: su
aplicación efectiva se comprueba en el historial Flyway de cada entorno.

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

V164 repite el patrón en `notice_dispatch` (`organization_id NOT NULL`, sin default ni backfill): la
propia migración indica que una base que ya tenga avisos debe recrearse.
