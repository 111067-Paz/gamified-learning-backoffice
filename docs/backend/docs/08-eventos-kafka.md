# 08 — Eventos con Kafka

Broker elegido: **Kafka** (ADR-003). **RabbitMQ** queda como alternativa. Mismos patrones de confiabilidad: **Outbox + at-least-once + idempotencia**.

## Envelope común (`EventEnvelope<T>`)

Todos los eventos de la plataforma se publican en el Value de Kafka serializados en JSON bajo el contrato canónico acordado con Tema 11 (Notificaciones):

```json
{
  "event_id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "event_type": "GLOBAL_CONFIGURATION_CHANGED",
  "event_version": 1,
  "timestamp": "2026-09-20T14:30:00Z",
  "producer": "tema-12-backoffice-service",
  "payload": {}
}
```

El sobre viaja en `snake_case` (`contratos-kafka`) y `event_version` es siempre `1`. El payload de `GLOBAL_CONFIGURATION_CHANGED` está en `docs/Contracts/CONTRATOS_JSON.md` §2.1.

> **Metadatos de Transporte (Headers de Kafka):** `traceparent`, `X-Request-Id`, `actorId` y `role` no van en el body; viajan en los **headers del registro de Kafka** para separar contexto de transporte de la carga útil de negocio.


## Topics y particiones

| Topic | Eventos | Rol Backoffice | Partición |
|---|---|---|---|
| `administration.events` | GlobalConfigurationChanged, ModelProviderChanged, ModelFunctionChanged | **Publica** | por `key` |
| `audit.events` (v1) | ParameterChanged, ModelProviderChanged, EvaluatorActivated, GlobalRead (auditoría RF-AUD-*) | **Publica** (T01 persiste) | por `actorId` |
| `identity.events` | AdminCreated/Deleted, AdminRecoveryExecuted, RoleChanged | Tema 01; payloads **pendientes de contrato** | por `actorId` |
| `retention.events` | RetentionDecisionCreated, DataAnonymized | Tema 01; payload acordado, schema externo **pendiente** | por `courseId` |
| `course.events` | CourseCreated/Activated/Archived, matrícula | **Consume** (lectura) | por `courseId` |
| `challenge.events` | **IntentoDesafioFinalizado** (hecho único con XP/monedas y desglose) · **IntentoDesafioCerrado** | **Consume** (read models engagement) | por `courseId` |
| `bank.events` | **AccountBalanceChanged** (saldo por alumno/curso) | **Consume** (frescura; REST para replay) | por `courseId` |
| `survey.events`, `ranking.events`, `roadmap.events` | eventos de los Temas 02 (encuestas CSAT)/10 | **Consume** (lectura) | por `courseId` |

> **T08 (Banco):** además del **REST** (`/api/bank/**`) para replay/inicial, **nos suscribimos** al evento de actualización de saldo por alumno/curso (nombre/payload a confirmar con Banco; naming alineado con la lista de canales que publica **T11**).
> **T03 (Desafíos):** ingesta por **eventos** (`challenge.events` — hecho único), no por endpoints de agregación (acordado con T03).

Cada **consumer group** pertenece a un consumidor. Idempotencia por `event_id` y `version` (descarta `v <= local`). Los read models se reconstruyen vía **contratos de lectura (REST)**. **Frescura de lectura ≤ 15 min** (decisión de arquitectura).

## Outbox

Persistir el cambio y el `OutboxMessage` en la **misma transacción**; un publisher envía luego al topic. Evita "commit sin evento". T01 usa el mismo mecanismo (`outbox_events`).

### Trazabilidad como headers de Kafka (US-02 T11)

Quien crea el `OutboxMessage` guarda en la fila el `X-Request-Id` y el `traceparent` del request HTTP (columnas opcionales `request_id` y `traceparent`). En los cambios de parámetro lo hace `ParameterChangeRecorderImpl`, que toma ambos valores del MDC que completa `GatewayAuthenticationFilter` (claves `MDC_REQUEST_ID` y `MDC_TRACEPARENT`). El publisher los reenvía como **headers de Kafka** con esos mismos nombres, también cuando deriva la fila al DLT. El envelope guardado en `payload` no se modifica. Una fila escrita fuera de un request HTTP se publica sin esos headers.

### Orden por clave de partición (HT06, 06B-T1)

La clave de partición de Kafka es la columna `param_key` de la fila. Aunque se llame así, el outbox es genérico: también la usan la auditoría, el riesgo y el export. El publisher garantiza que **las filas de una misma clave salen en el orden en que se crearon**:

- Una fila en backoff (`nextAttemptAt > now`) oculta a las más nuevas de su clave hasta que su ventana de reintento transcurre, evitando que una v2 adelante a una v1 que falló. Si múltiples filas de una misma clave están listas, se recuperan en el mismo lote en orden cronológico (`createdAt ASC, id ASC`).
- Dentro de un mismo ciclo, si una fila falla, el publisher salta las siguientes de esa clave y las retoma en el ciclo próximo. Las demás claves siguen.
- Una fila `PUBLISHED` o `DEAD_LETTER` no bloquea a las siguientes. Si el DLT también falla, la fila queda en backoff y sigue bloqueando su clave.
- Si dos filas de una clave tienen el mismo instante de creación, se ordenan por `id` para que el orden sea determinista.

**Qué puede asumir un consumidor:**

- Dentro de una clave (una partición) los eventos llegan en orden de ocurrencia. **Entre claves distintas no hay orden.**
- La entrega es *at-least-once*: puede haber duplicados, por eso se mantiene la idempotencia por `event_id` y `version` (ver la sección siguiente).
- Un evento enviado al DLT deja un **hueco en las versiones** de su clave: el consumidor no debe asumir que las versiones son contiguas, solo que nunca decrecen.

#### Supuestos y consideraciones de concurrencia (06B-T5)

- **Instancia única del publisher:** La garantía de orden estricto asume una **única instancia activa del publisher** (o un scheduler con exclusión mutua como ShedLock). Sin reserva pesimista de filas (`SELECT ... FOR UPDATE SKIP LOCKED` a nivel de base de datos), dos réplicas paralelas del publisher podrían tomar el mismo lote, generando duplicados de red y potencial inversión en la llegada a Kafka si una réplica sufre pausas de GC. La reserva transaccional de filas queda registrada como mejora futura de infraestructura.
- **Asignación de `createdAt`:** El timestamp se define al instanciar la entidad y no al momento de commit de la transacción. En el dominio de parámetros esto no presenta riesgo porque la versión del parámetro y el lock de base de datos serializan las mutaciones, pero debe tenerse presente para eventos de auditoría y riesgo si existieran transacciones concurrentes prolongadas sobre la misma clave.
- **Desempate por `id`:** Cuando dos filas de una misma clave coinciden en el mismo instante de `createdAt`, el orden se resuelve determinísticamente por comparación de UUID (sin signo, idéntico a PostgreSQL). Si en el futuro se requiriera reflejar estrictamente el orden de inserción entre colisiones simultáneas, convendrá incorporar una columna secuencial (`BIGSERIAL` / secuencia).
- **Indexación a futuro:** Ante un crecimiento sustancial de la tabla `administration.outbox_message`, se recomienda crear un índice compuesto sobre `(status, param_key, next_attempt_at, created_at)` para optimizar la subconsulta correlacionada `NOT EXISTS`.

## Idempotencia

Cada evento lleva `event_id`; el consumidor registra los procesados en `ProcessedEvent(event_id, consumer)` y ignora duplicados.

## Retención (acuerdo con T01)

Al recibir `DataAnonymized`/`RetentionDecisionCreated` (payload `entityType`/`entityId`), el Backoffice **alinea sus read models de reporting** (purga/anonimiza el dato correspondiente). **Nunca purga por su cuenta** ni inicia retención.

## Flujo de ejemplo

```text
Administration & Configuration Service
  │ GlobalConfigurationChanged / ModelProviderChanged (administration.events)
  │ ParameterChanged / ModelProviderChanged / EvaluatorActivated / GlobalRead (audit.events)
  ▼
Kafka
  ├──► Temas 03/05/07/08/10 (consumen la configuración)
  └──► Tema 01 — persiste auditoría (audit.events)
```

```text
Temas 02/04/05/07/08/10
  │ eventos de cohorte, encuestas, práctica, evaluación, banco, roadmap
  ▼
Kafka (topics de cada tema)
  ▼
Reporting & Analytics Service (consumer group: reporting → read models)
```

> Fuente: `backoffice_backend_requerimientos_arquitectura.md` (§11-§14, §12 topics).