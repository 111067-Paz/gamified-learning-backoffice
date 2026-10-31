# 06 — Patrones de diseño aplicados

> Mapa de los patrones que **existen en el código**, con el paquete o clase concreta. Si un patrón
> del diseño original no está implementado, no figura acá.

## Capas y separación de responsabilidades

- **Controller delgado → interfaz de servicio → implementación → repositorio/entidad.**
  Ejemplo: `ParameterController` → `GlobalParameterService` → `GlobalParameterServiceImpl` →
  `GlobalParameterRepository`.
- **DTOs en el borde**: las entidades JPA nunca se serializan. El mapeo se hace con **ModelMapper**
  (bean único en `configs/MappersConfig`) o mappers explícitos cuando el mapeo por reflexión no
  alcanza.
- **Validación declarativa** con Jakarta Validation en los DTOs (`@NotBlank`, `@Size`, `@Pattern`,
  `@Min`, `@Max`) y reglas de negocio en servicios/estrategias.

## Strategy — validación de parámetros

`administration.services.strategies.ParameterValidationStrategy` con implementaciones por tipo:

| Estrategia | Tipo |
|---|---|
| `IntegerValidationStrategy` | `INTEGER` |
| `DecimalValidationStrategy` | `DECIMAL` |
| `BooleanValidationStrategy` | `BOOLEAN` |
| `StringValidationStrategy` | `STRING` |
| `ArrayValidationStrategy` | `ARRAY` |
| `JsonStructureValidationStrategy` | `OBJECT` / estructuras con reglas |

`StrategyValidationHelper` y `StructureRelationRules` resuelven reglas compuestas (rangos,
relaciones entre claves, valores permitidos). Agregar un tipo nuevo = agregar una estrategia, no
un `if` en el servicio.

También se usa Strategy en `ActivityQueryStrategy` (reporting) para consultar actividad según la
fuente.

## Specification — filtros de auditoría

`AuditHistorySpecifications` compone los filtros de `GET /audit` (recurso, actor, tipos, rango)
con Criteria API, sin concatenar SQL.

## Adapter / Port — integraciones externas

| Puerto | Adaptador real | Adaptador de respaldo |
|---|---|---|
| `TeacherMembershipPort` | `T02TeacherMembershipAdapter` | `FailClosedTeacherMembershipAdapter` |
| `CohortLivesConfigPort` | `T02CohortLivesConfigAdapter` | `GlobalCohortLivesConfigAdapter` |
| `LlmAdminClient` | `T07LlmAdminClient` | `DefaultLlmAdminClient` (stub) |
| `LlmProviderClient` | `T07LlmProviderClient` | `DefaultLlmProviderClient` (stub) |
| `LlmCalibrationClient` | `T07LlmCalibrationClient` | `DefaultLlmCalibrationClient` (stub) |
| `StudentLivesLookupPort` | `T08LivesAvailabilityAdapter` | Sin siembra REST si el flag está apagado |
| `IdentityAuditClient` | `IdentityAuditClientImpl` | — |

El adaptador se elige por configuración (`app.integration.t07.enabled`,
`reporting.access.t02-membership-enabled`, `reporting.access.t02-course-config-enabled`). Los
stubs permiten levantar el servicio y correr tests sin T07/T02.

## Decorator — vidas del panel docente

`LivesAwareTeacherPanelService` (`@Primary`) envuelve al servicio del panel por curso y completa
`current_lives` desde el read model V51. Encola la consulta REST de alumnos sin saldo o con
siembra vencida, sin bloquear el request. `StudentLivesEventProjection` actualiza por eventos:
se copia el saldo completo y un evento prevalece sobre cualquier siembra.

## Facade — gobernanza LLM

Los controllers de `/llm/**` no calculan nada: delegan en `LlmCalibrationService` /
`LlmModelService`, que a su vez hablan con T07. La respuesta de T07 se retransmite sin reinterpretar
(salvo el envelope HTTP y los códigos de error).

## Transactional Outbox

`administration.outbox_message` + `OutboxPublisherServiceImpl`.

Flujo:

1. El servicio persiste la entidad de negocio **y** la fila de outbox en la misma transacción.
2. El publisher programado toma un lote de filas `PENDING`/`FAILED` vencidas.
3. Publica con `acks=all`; si falla, incrementa intentos y aplica backoff exponencial
   (2 s → 120 s, 5 intentos).
4. Al agotar intentos publica al `.DLT` y marca `DEAD_LETTER`.
5. La clave de partición es `param_key`; las filas de una misma clave mantienen orden y una fila en
   backoff bloquea a las siguientes de esa clave.

## Idempotencia

- **De entrada HTTP**: `Idempotency-Key` + `administration.idempotency_key` (respuesta cacheada).
  Se usa en `PUT /parameters/{key}`, `PUT /git-integrations/organization-repository` y
  `POST /reports/alerts/manual`; en `POST /llm/golden-set/runs` es opcional y la genera el servicio
  si falta.
- **De flujo**: `administration.git_integration_idempotency` evita repetir el `PUT` de Git por organización;
  `manual_alert` tiene `(created_by, idempotency_key)` único y `request_hash` para detectar cuerpos
  distintos con la misma clave.
- **De consumo**: `ProcessedEventRegistry` (`JpaProcessedEventRegistry` en producción,
  `InMemoryProcessedEventRegistry` en tests) registra `(event_id, consumer)`.

## Consumidor idempotente + checkpoint

`ReadModelProjector` / `ReadModelProjectionJob`:

- Lee `ingested_event` en lotes de 500.
- Guarda la posición en `projection_checkpoint` (`last_received_at` + `last_event_row_id`).
- Aplica un margen de seguridad (`safety-lag-ms`) para no proyectar eventos que todavía pueden
  llegar fuera de orden.
- Ante fallos consecutivos baja a procesamiento de a uno; si un evento falla repetidamente, lo
  saltea y lo registra.

## RLS y contexto de tenant

`ReportScopeResolver` + `ReportScopeGuard` + `ScopedReportRunner`:

- Resuelven el alcance del usuario (curso concreto o `ALL` para ADMIN).
- Abren la transacción fijando `app.current_course`.
- `ReportTemplateCourseGuard` y `ExportAccessGuard` impiden que una plantilla o exportación de un
  curso se use desde otro.
- Si la verificación de pertenencia con T02 está habilitada y falla, el resultado es **fail-closed**
  (403), no un acceso abierto.

## Allow-list y catálogo con disponibilidad

`ReportMetricCatalog` define un enum cerrado de métricas, su tema de origen y una regla de
disponibilidad:

- `OWN_DATA` → disponible siempre.
- `CONTRACT` → disponible si `source_contract.contract_status = AGREED`.
- `NOT_PROVIDED` → el tema no provee el dato.

`GET /reports/metrics` y `POST /reports/run` usan el mismo catálogo, así que una métrica no
disponible se informa en `unavailable_metrics` en lugar de inventar un valor.

## Feature flags por configuración

| Flag | Efecto |
|---|---|
| `ingestion.sources.t05/t07/t08/t10.enabled` | Activa/desactiva consumidores |
| `reporting.projection.enabled` | Activa la proyección al read model |
| `reporting.access.t02-membership-enabled` | Verifica pertenencia docente en T02 |
| `reporting.access.t02-course-config-enabled` | Lee PAR-12 efectivo desde T02 |
| `reporting.t08-lives.enabled` | Siembra REST de vidas en segundo plano, independiente de la ingesta Kafka |
| `app.integration.t07.enabled` | Usa clientes reales de T07 o stubs |
| `parameters.catalog.consumer.enabled` | Activa el consumidor del catálogo declarado |

Los flags permiten integrar sin bloquear el despliegue y volver atrás sin cambiar código.

## Errores como contrato

`GlobalExceptionHandler` centraliza las excepciones y las traduce a `ProblemDetail` con
`BackofficeErrorCode`. `ValidationErrors` normaliza los errores de campo y `WireFieldNames`
traduce nombres Java a los del cable (`snake_case`). Los rechazos de seguridad se traducen en el
filtro (`ErrorApiSecurityHandler`) porque ocurren antes del `DispatcherServlet`.

## Scheduling

`@Scheduled` con pool dedicado (`spring.task.scheduling.pool.size=5`) y apagado ordenado
(`await-termination=true`, 30 s). Tareas: outbox, proyección/riesgo, limpieza de exportaciones y
evaluador de alertas.

## Lo que **no** se usa

- No hay microservicios separados ni Config Server.
- No hay Vault propio: los secretos llegan por variables de entorno o por el archivo que renderiza
  Vault Agent (`spring.config.import=optional:file:/run/secrets/app.env`).
- No hay `@Data` en entidades, `@Autowired` en producción, `var`, FQCN ni estrategia global de
  nombres Jackson.
