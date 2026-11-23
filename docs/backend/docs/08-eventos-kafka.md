# 08 — Eventos con Kafka

> Topics, grupos y eventos **reales** al 27/10/2026 (`303c837a`); la sección de organización, los
> consumidores, los reintentos y los contratos de lectura se contrastaron con `develop` al
> 02/11/2026 (`cc5c1dfb`). Kafka (y su catálogo de topics) lo provee **T11**; el Backoffice no
> crea topics.

## Sobre canónico

Todos los eventos viajan como JSON en el **value** del registro, con el sobre común acordado con
T11. Los eventos de configuración incluyen además `organization_id`:

```json
{
  "event_id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "event_type": "GLOBAL_CONFIGURATION_CHANGED",
  "event_version": 1,
  "timestamp": "2026-10-23T16:20:00Z",
  "producer": "tema-12-backoffice-service",
  "organization_id": null,
  "payload": {}
}
```

- `event_version` es siempre `1` (versión del esquema, no del dato).
- `organization_id` es nullable en `GLOBAL_CONFIGURATION_CHANGED`: UUID para cambios tenant,
  `null` para cambios de plataforma.
- Las claves de todos los niveles van en `snake_case`.
- La **key** del registro es la clave de partición; define el orden.
- `traceparent` y `X-Request-Id` viajan como **headers** del registro, no en el cuerpo.
- Los payloads de auditoría llevan `action`, `target`, `target_key`, `old_value`, `new_value`,
  `actor_id` y `actor_role`.

## Organización en los eventos (tras V150)

Al 02/11/2026 (`cc5c1dfb`) el sobre admite un campo `organization_id` y el registro puede llevar el
header `organization_id`. Los consumers de reporting lo exigen:

- `KafkaOrganizationResolver` toma la organización del sobre o del header. Si ambos existen y no
  coinciden, si falta, o si la organización es desconocida o está suspendida, el registro se
  rechaza (`ORGANIZATION_MISMATCH` y afines en `reporting.ingestion_failure`, V155). Los eventos
  del catálogo de parámetros son de plataforma y no llevan organización (`processed_event` admite
  `organization_id` nulo solo para `PARAMETER_CATALOG_DECLARED`).
- `OrganizationLifecycleConsumer` escucha `users.events` (grupo
  `backoffice-organization-status-v1`, `auto.offset.reset=earliest`) y guarda en
  `reporting.organization_status` el estado `ACTIVE` o `SUSPENDED` de
  `ORGANIZATION_CREATED`, `ORGANIZATION_SUSPENDED` y `ORGANIZATION_REACTIVATED`. Ignora el evento
  si el productor no es `tema-01-users-service`, si la versión no es `1`, o si la organización del
  sobre, del payload, de la key y del header no coinciden.
- `CourseOrganizationGuard` aprende de los eventos de Cursos qué organización es dueña de cada
  curso (`reporting.course_organization`) y rechaza un evento cuyo curso pertenece a otra
  organización.
- `administration.outbox_message` tiene la columna nullable `organization_id` (V150).

## Topics que publica el Backoffice

| Topic | Evento | Partition key | Cuándo |
|---|---|---|---|
| `administration.events` | `GLOBAL_CONFIGURATION_CHANGED` | `param_key` | Cambio de un parámetro global |
| `administration.events` | `PARAMETER_DEFINITION_CREATED` | `param_key` | Alta de una definición dinámica |
| `identity.audit.events` | `PARAMETER_CHANGED` | `actor_id` | Cambio de parámetro (incluye seeds) |
| `identity.audit.events` | `SYSTEM_SETTING_CHANGED` | `actor_id` | Cambio de SYS-01..08 |
| `notifications.events` | `EXPORT_READY` | `requester_id` (quien pidió el export) | Exportación terminada |
| `notifications.events` | `STUDENT_AT_HIGH_RISK` | `student_id` | Transición de un alumno a RED |
| `notifications.events` | `MANUAL_STUDENT_NOTICE_REQUESTED` | `student_id` | Aviso manual a un alumno |

En `notifications.events` la key es siempre **el destinatario** del aviso, el mismo id que viaja
en el payload (`student_id`; en `EXPORT_READY`, también `requester_id`). Así el orden se mantiene
por persona, y un mensaje atascado no frena los avisos de todo un curso (issue #182).

`GLOBAL_CONFIGURATION_CHANGED` lleva `organization_id: null` para cambios de plataforma y el UUID
de la organización en el envelope para cambios tenant, incluyendo claves `org.*`. Se conserva
`param_key` como partition key.

> `PARAMETER_DEFINITION_CREATED` se publica en `administration.events` (no en el topic de
> auditoría), pero también se puede consultar por `GET /audit`.

### Payloads destacados

**`EXPORT_READY`**

```json
{
  "export_id": "uuid",
  "requester_id": "uuid-o-id",
  "course_id": "COH-2026-2W2",
  "export_type": "CSV",
  "file_url": "/api/backoffice/reports/exports/{id}/download",
  "expires_at": "2026-10-24T16:20:00Z"
}
```

**`STUDENT_AT_HIGH_RISK`**

```json
{
  "course_id": "COH-2026-2W2",
  "student_id": "uuid",
  "risk_score": 0.62,
  "risk_level": "HIGH",
  "inactivity_days": 12,
  "failed_attempts_rate": 0.62,
  "risk_factors": ["INACTIVIDAD", "TASA_REPROBACION"],
  "recommended_action": "Intervencion docente recomendada",
  "occurred_at": "2026-10-23T16:20:00Z"
}
```

- `risk_level` viaja como `HIGH` (contratos-kafka v8), no como el `RED` interno del read model.
- `failed_attempts_rate` es una **fracción 0–1**, no un porcentaje.
- Hoy `risk_score` lleva el mismo valor que `failed_attempts_rate` (el servicio no calcula un score
  compuesto aparte).
- `recommended_action` sigue leyendo el alias viejo `suggested_action` de otros productores.

**`MANUAL_STUDENT_NOTICE_REQUESTED`**: `notice_id`, `course_cohort_id`, `course_id`, `student_id`,
`reason`, `sent_by`, `source`.

## Topics que consume

| Consumidor | Topic | Grupo | Qué hace |
|---|---|---|---|
| `ChallengeEventConsumer` | `challenges.events` | `tema-12-backoffice-group` | Guarda intentos/resultados de desafíos |
| `CourseEventConsumer` | `courses.events` | `tema-12-backoffice-group` | Auditoría de cursos (ver sección siguiente), padrón, encuestas y cohortes archivadas: `SURVEY_SUBMITTED` y `SURVEY_SUMMARY_CLOSED` (con `INGESTION_T02_SURVEY_ENABLED`) y los conteos de estado académico final de `COURSE_COHORT_ARCHIVED` (con `INGESTION_T02_COHORT_ARCHIVED_ENABLED`); el padrón (`ROSTER_UPDATED`) lo proyecta `ReadModelProjectionJob` |
| `EconomyTransactionConsumer` | `accounting.events` | `tema-12-backoffice-group` | Transacciones de T08; `LIFE_CREDITED` / `LIFE_DEBITED` además actualizan las vidas |
| `RoadmapEventConsumer` | `roadmap.events` | `tema-12-backoffice-group` | `NODE_COMPLETED`, `NODE_UNLOCKED`, `BADGE_AWARDED` y `ROADMAP_MANDATORY_AVAILABILITY_CHANGED` (contrato `roadmap-events-v1`, tpi-roadmap#360). No hay eventos de nivel, promoción ni abandono |
| `LlmEventConsumer` | `llm.events` | `tema-12-backoffice-group` | `SCORE_CALCULATED`, `SCORE_DEFERRED` y proyección de auditoría de credenciales de IA (`PROVIDER_CREDENTIAL_*`, con `AUDIT_LLM_CREDENTIAL_EVENTS_ENABLED`) |
| `OrganizationLifecycleConsumer` | `users.events` | `backoffice-organization-status-v1` | Actualiza estado y crea idempotentemente el override PAR-26 al recibir `ORGANIZATION_CREATED` |
| `ReferenceConfigConsumer` | `administration.events` | `tema-12-backoffice-group` | Refresca la configuración de referencia local al cambiar un parámetro |
| `ParameterCatalogConsumer` | `users.events`, `courses.events`, `challenges.events`, `llm.events`, `accounting.events`, `market.events`, `roadmap.events` | `tema-12-backoffice-catalog-group` | Procesa `PARAMETER_CATALOG_DECLARED` (contratos-kafka v11) |

> `sandbox.events` pertenece a Sandbox (T06) y **Backoffice no lo consume**. T10 usa
> `roadmap.events`: V27 corrigió el registro de `reporting.source_contract` que V14 había
> sembrado con `sandbox.events` por error. Ver `RoadmapEventConsumer` y
> `V27__reporting_source_contract_roadmap_topic.sql`.

`OrganizationLifecycleConsumer` acepta el envelope de Users (`producer=tema-01-users-service`,
`event_version=1`, `organization_id`), compara organización de envelope, payload, key y header, y
envía registros malformados al DLT de `users.events`. El estado de la organización se aplica
siempre, antes de mirar los dominios: una organización nueva queda `ACTIVE` aunque sus dominios
falten o estén mal, así su ingesta no se rechaza. Para `ORGANIZATION_CREATED`, el payload puede
incluir `allowedEmailDomains` (también se acepta `allowed_email_domains`) como array de strings;
`[]` es válido. Sin el campo no se crea override (PAR-26 queda sin restricción); si no es un array
de dominios válidos, el registro va al DLT y el estado igual queda aplicado. El consumidor inserta
un único override PAR-26 por organización, con versión mayor a la de plataforma, y su historial;
una reentrega no reemplaza valores posteriores administrados por esa organización.

Los eventos `PARAMETER_CATALOG_DECLARED` pueden incluir `scope` en cada parámetro: si se omite,
Backoffice persiste `ORGANIZATION`; `PLATFORM` impide crear una definición tenant asociada.

Los topics y grupos se configuran por propiedades:

```properties
ingestion.consumer.group-id=tema-12-backoffice-group
ingestion.topics.challenges-events=challenges.events
ingestion.topics.courses-events=courses.events
ingestion.topics.accounting-events=accounting.events
ingestion.topics.roadmap-events=roadmap.events
ingestion.topics.llm-events=llm.events
parameters.catalog.consumer.group-id=tema-12-backoffice-catalog-group
parameters.catalog.topics=users.events,courses.events,challenges.events,llm.events,accounting.events,market.events,roadmap.events
```

## Proyección de auditoría de cursos

`CourseEventConsumer` llama a `CourseAuditEventParser` y `CourseAuditProjector` en la transacción
del listener para `COURSE_COHORT_ACTIVATED`, `COURSE_COHORT_ARCHIVED`, `PROFESSOR_ASSIGNED`,
`PROFESSOR_UNASSIGNED` y `COURSE_COHORT_AI_TOGGLED`. Escribe en `administration.audit_entry`
con `entity_type = COURSE_COHORT` y `source = course-service`; `COURSE_PARAMETERS_CHANGED`
queda fuera porque no permite atribuir una acción humana con valores auditables.

- **Idempotencia:** consumidor propio `courses-audit-consumer` en `reporting.processed_event`,
  consulta `existsBySourceAndSourceEventId` y respaldo del índice único parcial
  `(source, source_event_id)` de `audit_entry` (V178). Un duplicado, un payload inválido o un
  curso perteneciente a otra organización no vuelve a resolver nombres.
- **Fallos:** fuera de `COURSE_COHORT_ARCHIVED` con conteos habilitados, una excepción de
  proyección revierte toda la transacción (`DefaultErrorHandler` reintenta por defecto 3 veces
  cada 2000 ms y envía a `courses.events.DLT`). En `COURSE_COHORT_ARCHIVED` con
  `reporting.ingestion.t02-cohort-archived-enabled=true`, los conteos finales y el marcador de ciclo
  de vida se confirman en TX A y la proyección de auditoría corre en TX B separada: si TX B falla,
  los conteos no se revierten ni van al DLT (se registra `WARN`, la métrica
  `backoffice_audit_write_failures_total` y un fallo `PROCESSING_ERROR` con `dead_lettered=false`).
  Un payload malformado o una cohorte que no coincide con la key va directamente a DLT con
  diagnóstico, sin reservar el `event_id`. Los fallos al resolver nombres no abortan.
- **Flag independiente:** `audit.course-events.enabled` (`AUDIT_COURSE_EVENTS_ENABLED`) vale
  `true` por defecto. La auditoría corre después de validar organización y pertenencia del curso y
  es independiente de `reporting.ingestion.t02-cohort-archived-enabled`: apagar los conteos no
  apaga la auditoría. Apagar la auditoría no detiene la ingesta; al reactivarla no recupera eventos
  ya consumidos. Solo una nueva ejecución del SQL de V180 puede recuperar lo retenido en
  `ingested_event`.
- **Historial:** V180 recupera los cinco tipos retenidos, sin nombres históricos. Para los límites
  del archivado previo y la consulta de conteos obligatoria antes de desplegar, ver el
  [plan, Fase 3](../../Task/plan-auditoria-admin.md#fase-3--cursos-camino-b-lo-que-ya-llega-por-coursesevents-m).

## Proyección de auditoría de credenciales LLM

`LlmEventConsumer` delega en `LlmCredentialAuditIngestionHandler`, `LlmCredentialAuditEventParser` y
`LlmCredentialAuditProjector` los seis eventos `PROVIDER_CREDENTIAL_*` publicados por T07 en
`llm.events` (`CREATED`, `UPDATED`, `SECRET_ROTATED`, `DISABLED`, `FUNDS_TOPPED_UP` y `FUNDS_SET`;
contrato `platform-org/platform-service#511` / PR `#536`). Escribe en `administration.audit_entry` con
`entity_type = LLM_CREDENTIAL`, `source = llm-service`, clave estable `credential/{first8}`
(`AuditKeys.credential(credentialId)`) y nombre histórico en `entity_label` (`display_name`), sin
exponer secretos, máscaras ni valores de configuración.

- **Alcance:** solo se proyectan `GLOBAL` y `COURSE`. Los alcances personales (`PERSONAL`, `USER`,
  `STUDENT`) se ignoran en silencio; un `scope` ausente o desconocido se rechaza como inválido y va a
  `llm.events.DLT`.
- **Idempotencia y transacciones:** el listener no abre transacción; el lookup del nombre del actor
  corre fuera de transacción y se omite si el evento ya fue proyectado. La deduplicación
  (`llm-credential-audit-consumer` en `reporting.processed_event`) y la escritura en `audit_entry`
  (respaldada por `(source, source_event_id)`) corren en una misma transacción.
- **Flag independiente (sin recuperación local):** `audit.llm-credential-events.enabled`
  (`AUDIT_LLM_CREDENTIAL_EVENTS_ENABLED`) vale `true` por defecto y depende de que el consumidor de
  T07 esté encendido (`ingestion.sources.t07.enabled`). A diferencia de la auditoría de cursos, estos
  eventos **no se guardan en `reporting.ingested_event`**: mientras el flag esté en `false`, los
  mensajes se consumen y se descartan (el offset de Kafka avanza), y al reactivarlo **no se pueden
  recuperar** desde la base local.

## Flags de ingesta

| Flag | Default | Efecto |
|---|---|---|
| `ingestion.sources.t08.enabled` | `false` | Habilita `accounting.events` y la proyección de vidas |
| `reporting.t08-lives.enabled` | `false` | Siembra REST de vidas en segundo plano; no registra un consumidor Kafka |
| `ingestion.sources.t07.enabled` | `false` | Habilita `llm.events` |
| `ingestion.sources.t10.enabled` | `false` | Habilita `roadmap.events` |
| `ingestion.sources.t05.enabled` | `false` | Habilita eventos de T05 que llegan por `challenges.events` |
| `ingestion.sources.t05.event-types` | vacío | Lista blanca de eventos de T05 a guardar |
| `reporting.projection.t02-roster-enabled` | `false` | Usa padrón de T02 en vez de derivarlo de T03 |
| `reporting.ingestion.t02-cohort-archived-enabled` | `false` (`true` en el perfil `prod`) | Guarda `final_academic_status_counts` y `validated_enrollments` de `COURSE_COHORT_ARCHIVED` de T02 (tabla `reporting.cohort_academic_outcome`, V172). Apagada, omite los conteos; la proyección de auditoría anterior puede registrarlo y contarlo si está habilitada |
| `reporting.ingestion.t02-survey-enabled` | `false` (`true` en el perfil `prod`) | Habilita `SURVEY_SUBMITTED` y `SURVEY_SUMMARY_CLOSED` de T02. Apagada, esos eventos se ignoran sin registrarlos ni contarlos (reingesta en `09-despliegue.md`) |
| `audit.course-events.enabled` | `true` | Proyecta los cinco eventos de gobierno de cursos; independiente del flag de conteos de archivado |
| `audit.llm-credential-events.enabled` | `true` | Proyecta los seis eventos `PROVIDER_CREDENTIAL_*` de T07 en `llm.events`; apagado, los eventos se descartan y no se recuperan al reactivarlo (no se guardan en `ingested_event`) |
| `parameters.catalog.consumer.enabled` | `false` | Habilita el catálogo declarado |

Los flags de consumidores controlan su registro; T05 comparte el consumidor de desafíos y se
filtra dentro de él. La siembra REST tiene su propio flag y no depende del registro de un listener.

Para recibir catálogos, habilitar `PARAMETERS_CATALOG_CONSUMER_ENABLED=true` en el entorno del despliegue. En `.tpi/platform` el compose lo deja encendido por defecto (`true`); definirlo en `false` en el `.env` del servicio lo apaga. Fuera de ese compose, el default de la aplicación sigue siendo `false`. `PARAMETERS_CATALOG_TOPICS` permite acotar los topics escuchados, por ejemplo `llm.events` para una verificación limitada a T07; todos los topics configurados deben estar provisionados por T11, ya que el broker no crea topics automáticamente.

El consumidor usa `auto.offset.reset=earliest` solo cuando el grupo aún no tiene offsets confirmados, y no puede leer mensajes que ya expiraron por la retención del broker. Para verificar T07, hacer una consulta autenticada a `GET /api/backoffice/parameters/capabilities?owner=T07_LLM` con rol `ADMIN`/`PROFESSOR` o rol `MS` y autoridad `backoffice.parameters.read` (se mantiene compatibilidad con `SCOPE_READ_PARAMS`). Comparar `catalog_version` y `parameters` con la declaración publicada; inspeccionar `rejected` y `drift` como señales de validación, no asumir que estarán vacíos sin comprobar la respuesta.

## Outbox y orden

1. La entidad de negocio y la fila de `administration.outbox_message` se escriben en **la misma
   transacción** (`Propagation.MANDATORY`).
2. El publisher toma hasta 100 filas listas, en orden `createdAt ASC, id ASC`.
3. La key es `param_key` (o el `partitionKey` del evento: actor, alumno o solicitante).
4. Una fila en backoff **bloquea a las siguientes de su misma key**; las demás keys siguen.
5. Reintentos: 5, con backoff exponencial de 2 s a 120 s.
6. Al agotar intentos, la fila se publica en `<topic>.DLT` y queda `DEAD_LETTER`. Si el DLT también
   falla, sigue en backoff y no se pierde.

La garantía de orden asume **una sola instancia activa del publisher**. Con varias réplicas la
asegura un lock distribuido (ShedLock, `administration.shedlock`, V169): solo una réplica corre el
publisher a la vez. Los detalles y sus límites están en
[09](09-despliegue.md#limitaciones-conocidas).

## Idempotencia y DLT de consumo

- Cada consumidor registra `(event_id, consumer)` en `reporting.processed_event`; si ya existe, se
  ignora el evento.
- Un evento con JSON inválido, sin `event_id`, con `event_version` distinta de `1` o con payload
  incompleto se envía al **DLT del topic de origen** (`DeadLetterPublisher`) con el motivo. Un
  evento válido cuyo procesamiento lanza una excepción se reentrega 3 veces antes de ir al DLT
  (ver [09](09-despliegue.md#limitaciones-conocidas)).
- Un evento salteado deja un hueco en la secuencia: los consumidores no deben asumir versiones
  contiguas.
- Los descartes deliberados de una fuente filtrada (tipo no aceptado, organización o curso
  rechazado) y los de un productor ajeno al consumidor no se copian al DLT del topic: se cuentan
  en `backoffice.ingestion.dropped` con su motivo (`type_not_accepted`, `unreadable`,
  `organization_mismatch` o `producer_not_accepted`) y dejan un único WARN con la causa segura.
- La ingesta **no ordena por versión**: cada evento es un hecho independiente. El orden por versión
  solo aplica a los parámetros, donde se descarta un `payload.version` menor o igual al último
  aplicado para esa key.

## Contratos de lectura

`reporting.source_contract` registra, por tema:

| Tema | Topic actual | Mecanismo | Estado |
|---|---|---|---|
| T02 Cursos | `courses.events` | KAFKA | `AGREED` v1 (V170) |
| T03 Desafíos | `challenges.events` | KAFKA | `AGREED` v1 |
| T04 Teóricos | — | REST | `AGREED` v1 (V171) |
| T05 Prácticos | `challenges.events` | KAFKA | `PENDING` |
| T07 Evaluación LLM | `llm.events` | KAFKA | `IN_PROGRESS` |
| T08 Banco | `accounting.events` | KAFKA_REST | `AGREED` v1 |
| T10 Roadmap | `roadmap.events` | KAFKA | `IN_PROGRESS` |

`GET /reports/contracts` cruza esta tabla con `ingestion_counter` para mostrar frescura y estado.
T04 es REST: el front lee `GET /api/theoretical-challenge/courses/{course_cohort_id}/summary`
([tpi-theoristcal-challenge#169](https://github.com/platform-org/platform-service/issues/169))
y no llegan eventos al Backoffice, así que su frescura es `NOT_APPLICABLE`, igual que un tema `NONE`.

## Frescura

- El umbral sale de **PAR-23** (15 minutos por defecto).
- `GET /reports/health/freshness` devuelve, por fuente: último evento, eventos procesados,
  duplicados, derivados a DLT, minutos sin eventos, `stale` y `health_status`
  (`HEALTHY`/`DEGRADED`/`STALE`).
- La proyección al read model corre cada 60 s (siempre por debajo de PAR-23).

## Flujo completo

```text
ADMIN cambia PAR-13
  → GlobalParameterServiceImpl (transacción)
      · global_parameter + versión
      · global_parameter_history
      · outbox: GLOBAL_CONFIGURATION_CHANGED (key PAR-13)
      · outbox: PARAMETER_CHANGED (topic identity.audit.events, key actor)
  → OutboxPublisher → Kafka
      · administration.events → consumidores de T03/T05/T07/T08/T10
      · identity.audit.events → T01 persiste auditoría
      · ReferenceConfigConsumer refresca la configuración local

T03 publica CHALLENGE_COMPLETED
  → ChallengeEventConsumer
      · dedupe en processed_event
      · sobre en ingested_event + contador
  → ReadModelProjectionJob (cada 60 s)
      · student_challenge_outcome + student_activity_summary
      · si pasa a RED: outbox STUDENT_AT_HIGH_RISK → notifications.events
```

## Vidas actuales de T08 (HU24, V51)

`RawEnvelopeIngestor` aplica `StudentLivesEventProjection` a `LIFE_CREDITED` y
`LIFE_DEBITED`. Lee curso, alumno y `current_lives` (admite los alias camelCase del contrato
anterior); guarda el saldo después del movimiento, sin sumar deltas ni descontar
`reserved_lives`. Valida IDs, saldo y timestamp antes de reservar la deduplicación; un payload
inutilizable se deriva a DLT. Entre eventos prevalece el de timestamp más reciente y un evento
gana sobre cualquier siembra REST. `event_version` sigue siendo versión del esquema.

## Catálogo declarado: compatibilidad vigente

- V52 autoriza los producers `market-service` y `tema-09-market-service` para T09.
- V55 cambia el owner y la clave de catálogo de T08 a `T08_ACCOUNTING`, conservando las
  autorizaciones anteriores y agregando `tema-08-accounting-service`.
- Contratos de T02 usan `snake_case`: `course_cohort_id`, `global_version`,
  `based_on_global_version`, `updated_by`, `updated_at`; `mode` es `DEFAULT` u
  `OVERRIDDEN`. Ver [contrato de parámetros dinámicos](../../Contracts/CONTRATOS_PARAMETROS_DINAMICOS.md).

## Scoring de T07: contrato registrado, activación separada

La PR #280 registra el acuerdo del 25/10 para `llm.events`: producer
`tema-07-llm-service`, key `attempt_id`, sobre snake_case v1.
`SCORE_CALCULATED` lleva intento, cohorte, alumno, rúbrica, score 0..100, dimensiones y
evaluador; `SCORE_DEFERRED` lleva intento, cohorte, alumno, motivo y `retry_from`.
Un diferido puede repetirse y un cálculo posterior cierra el diferido; el consumidor actual
solo acepta esos dos tipos, no `SCORE_DEFERRED_RETRY_EXHAUSTED`.
El acuerdo no enciende `INGESTION_T07_ENABLED` ni acredita un E2E desplegado.
Detalle: [respuesta de T07, §7](../../Contracts/CONTRATOS_T07_RESPUESTA.md).
