# 02 — Arquitectura del Backend

> Describe la arquitectura **implementada** en `develop` (`cc5c1dfb`, 02/11/2026).

## Estilo

Un **único microservicio** (`backoffice-service`), con **arquitectura en capas** dentro de cada
bounded context y **dos esquemas lógicos** sobre la misma base PostgreSQL:

- `administration`: configuración y gobernanza.
- `reporting`: ingesta, read models y reportes.

No hay "database per service" ni múltiples despliegues: hay **un despliegue** y **dos esquemas**
separados por responsabilidad. Las relaciones entre dominios de otros temas se modelan por IDs y
contratos (eventos/REST), nunca con FKs cruzadas.

## Diagrama de contexto

```text
Frontend BackOffice (repo 2026-PIV-TPI-FE)
        │ HTTPS
        ▼
API Gateway de plataforma (Tema 01)
  · valida JWT, exp y firma
  · elimina headers del cliente
  · inyecta X-Principal-Type, X-User-Id, X-User-Roles, X-Service-Scopes,
    traceparent y X-Request-Id
        │ /api/backoffice/**   (sin rewrite)
        ▼
backoffice-service (Spring Boot 4, Java 21)
  ├── administration  ──► esquema administration
  ├── reporting       ──► esquema reporting
  ├── common          ──► errores, eventos de plataforma, integración HTTP
  └── configs         ──► seguridad, Kafka, Eureka, OpenAPI, mappers, reloj
        │
        ├── PostgreSQL 16 (1 datasource, 2 esquemas, Flyway)
        ├── Kafka (topics provistos por T11)
        ├── Eureka (registro como backoffice-service)
        ├── T01 Identity (token de servicio, auditoría)
        ├── T02 Courses (pertenencia docente, configuración de cohorte)
        ├── T07 LLM (fachada ADMIN de calibración y modelos)
        ├── T08 Accounting (siembra REST de vidas en segundo plano)
        └── T05 Prácticos (verificación de la instalación Git de una organización)
```

## Capas y paquetes

Paquete base: `ar.edu.utn.frc.tup.p4`.

```text
administration/
├── controllers/   → REST delgados (parámetros, sistema, LLM, Git, auditoría)
├── services/      → interfaces de casos de uso
│   └── impl/      → implementaciones transaccionales
├── repositories/  → Spring Data JPA
├── entities/      → entidades JPA
├── dtos/          → request/response (snake_case en el cable)
├── mappers/       → mappers inyectables
├── exceptions/    → excepciones de dominio
├── consumers/     → ReferenceConfigConsumer, ParameterCatalogConsumer
└── services/...   → validadores, estrategias, outbox, auditoría

reporting/
├── controllers/   → reportes, plantillas, exportaciones, alertas, CSAT, ingesta
├── services/      → cálculo de métricas, riesgo, exportación, frescura
│   └── impl/
├── repositories/  → repositorios de lectura y agregaciones
├── entities/      → read models, jobs, alertas, contratos
├── dtos/
├── mappers/
├── consumers/     → ChallengeEventConsumer, CourseEventConsumer,
│                    EconomyTransactionConsumer, LlmEventConsumer,
│                    RoadmapEventConsumer

common/
├── ErrorApi.java            → DTO de cátedra (compatibilidad)
├── events/PlatformEventTypes.java
├── exceptions/              → BackofficeErrorCode, BackofficeException,
│                              ValidationErrors, WireFieldNames
└── integration/             → token de servicio, clientes HTTP, idempotencia

configs/                     → Security, GatewayAuthenticationFilter, Kafka,
                               OpenAPI, Clock, Eureka, Mappers,
                               OrganizationContext (tenant del request),
                               security/ (SecurityExpressions, BackofficePermissions,
                               ParameterReadAuthorization)
controllers/                 → PingController, GlobalExceptionHandler
```

Regla de dependencias: `controllers → services → repositories/entities`. Los controllers no
acceden a repositorios ni contienen reglas de negocio.

## Contrato con el Gateway

- El Gateway rutea `/api/backoffice/**` **sin reescribir el path**.
- Solo `/api/backoffice/public/**` es anónimo (callback de GitHub y ping público).
- Alias legacy que el servicio sigue exponiendo mientras el front migra:
  `/api/administration/parameters/**` y `/api/reports/**`.
- El servicio **no valida JWT**: confía en los headers del Gateway y autoriza con
  `@PreAuthorize` y `@RequirePermission` (ver [`07-seguridad.md`](07-seguridad.md)).
- La organización activa llega en `X-Organization-Id`; los datos de reporting se aíslan por
  organización y curso con RLS, y los overrides de parámetros viven en tablas `organization_*`.

## Sincronía vs. asincronía

| Mecanismo | Uso |
|---|---|
| REST síncrono | Lecturas de T02 (pertenencia docente, configuración de cohorte) y fachada ADMIN de T07. Siempre por el Gateway o por el cliente HTTP gestionado con token de servicio |
| Kafka | Ingesta de eventos de otros temas y publicación de configuración, auditoría y notificaciones |
| Outbox | Garantiza que un cambio de parámetro/sistema/auditoría/notificación no se pierda entre el commit y Kafka |

Los clientes HTTP usan `ManagedRestClientBuilders`, con timeouts, reintentos y propagación de
`X-Request-Id`/`traceparent`. Los clientes de T07 tienen implementaciones `Default*` (stub) para
poder operar sin T07 levantado (`app.integration.t07.enabled=false`).

## Persistencia y migraciones

- **Flyway** es la única fuente del esquema (`spring.flyway.locations=classpath:db/migration`).
- `ddl-auto=validate`: Hibernate valida, no crea ni altera.
- Dev: `baseline-on-migrate=true` y `out-of-order=true`.
- Prod: ambos en `false`; una migración fuera de orden detiene el arranque.
- 63 migraciones (`V1`..`V170`, con huecos) y 41 tablas. Ver
  [`04-modelo-datos.md`](04-modelo-datos.md).

## Consistencia e idempotencia

- **Outbox transaccional** (`administration.outbox_message`): la entidad y el evento se escriben en
  la misma transacción; un publisher programado los envía a Kafka.
- **Orden por clave**: las filas de una misma `param_key` salen en orden de creación; una fila en
  backoff bloquea a las siguientes de su clave.
- **Idempotencia de entrada**: `administration.idempotency_key` para `PUT`/`POST` críticos
  (`Idempotency-Key` obligatorio en parámetros, sistema y Git) y
  `administration.git_integration_idempotency` para el flujo de instalación.
- **Idempotencia de consumo**: `reporting.processed_event` por `(event_id, consumer)`.
- **DLT**: los eventos malformados o con versión no soportada se publican al `.DLT` del topic sin
  bloquear la partición.

## Tareas programadas

| Tarea | Frecuencia | Para qué |
|---|---|---|
| `OutboxPublisherServiceImpl` | cada 5 s (delay inicial 10 s) | Publicar outbox y reintentar con backoff |
| `ReadModelProjectionJob` | cada 60 s | Proyectar `ingested_event` al read model y recalcular riesgo |
| Refresco de riesgo | cada 60 min | Mover a RED a alumnos inactivos que nunca vuelven a emitir |
| `ExportJobCleanupScheduler` | cada hora | Expirar y borrar exportaciones vencidas |
| `AlertEvaluatorServiceImpl` | cron `0 */15 * * * *` | Evaluar umbrales de alertas |

El pool de scheduling es de 5 hilos y el shutdown espera hasta 30 s
(`spring.task.scheduling.shutdown.*`).

## Multitenancy y RLS

- El alcance de un PROFESSOR se limita por **RLS de PostgreSQL** (`V20`), no por filtros de
  aplicación: `ENABLE` + `FORCE ROW LEVEL SECURITY` sobre las tablas de reportes.
- Cada transacción de reporte fija `app.current_course`; ADMIN usa el sentinel `ALL`.
- La app debe conectarse con un rol **sin `SUPERUSER` ni `BYPASSRLS`** (por defecto
  `backoffice_rls`); si no, RLS no protege.
- La pertenencia docente se valida contra T02 cuando
  `reporting.access.t02-membership-enabled=true`; apagada, el criterio es fail-closed: PROFESSOR
  recibe 403 y ADMIN lee.

## Errores

Contrato único **RFC 9457 (`application/problem+json`)** con campos extra:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "max_tokens must be between 1 and 100000",
  "instance": "/api/backoffice/llm/models",
  "code": "VALIDATION_ERROR",
  "params": {},
  "errors": [{ "field": "max_tokens", "code": "VALIDATION_OUT_OF_RANGE", "params": {}, "message": "..." }],
  "timestamp": "2026-10-23T16:20:00Z",
  "error": "Bad Request",
  "message": "max_tokens must be between 1 and 100000"
}
```

`error` y `message` se mantienen por compatibilidad con el front existente y con el `ErrorApi` de
cátedra. Ver [`skills/SKILL-error-problemdetail.md`](../skills/SKILL-error-problemdetail.md).

## Observabilidad

- Actuator en el puerto `8081`: `health`, `info`, `prometheus`.
- Tracing W3C (`traceparent`) y `X-Request-Id` propagados a logs (`traceId`, `spanId`,
  `requestId` en el patrón de log).
- Access log en prod con duración del request y `rid`.
- Sin exponer detalles de health (`show-details=never`).

## Lectura de vidas sin bloquear el panel

`LivesAwareTeacherPanelService` decora el panel por curso y completa `current_lives` desde
`reporting.student_lives_balance` bajo RLS. Encola la siembra REST en un pool independiente
(2 hilos, cola de 20, un trabajo por curso en vuelo); el request no espera a T08 ni retiene una
conexión mientras responde ese servicio. Lo sembrado aparece en el próximo refresco.
`StudentLivesEventProjection` mantiene el saldo desde `accounting.events`; un evento prevalece
sobre la siembra. La migración real es V51, aunque descripciones iniciales de PR citan V49.
