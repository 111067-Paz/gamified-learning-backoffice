# SKILL — Publicar y consumir un evento (Kafka + Outbox)

## Publicar (productor)

### 1. Armá el payload

- DTO en `<contexto>/dtos/events/` con `@JsonProperty("snake_case")` en cada campo de más de una
  palabra.
- Nunca metas entidades ni credenciales. Solo IDs, valores de negocio y metadatos.

### 2. Encolá el evento en la misma transacción

```java
@Transactional(propagation = Propagation.MANDATORY)
void publicar() {
    // ... cambio de negocio ya persistido ...
    domainEventOutbox.append(OutboxEventRequestDto.builder()
            .aggregateType("ReportExport")
            .aggregateId(job.getId().toString())
            .partitionKey(job.getRequesterId()) // the recipient, as in the payload (#182)
            .eventType("EXPORT_READY")
            .payload(payload)
            .topic(notificationProperties.getTopic())
            .build());
}
```

- `DomainEventOutbox.append` exige una transacción de **escritura** en curso
  (`Propagation.MANDATORY`). Si la transacción es read-only, lanza `IllegalStateException`.
- El envelope de seis campos lo arma el outbox: no lo dupliques en el payload.
- Si el `append` falla, la transacción de negocio se revierte. No hay evento sin cambio ni cambio
  sin evento.

### 3. Dejá que el publisher lo saque

- `OutboxPublisherServiceImpl` toma hasta 100 filas `READY` por `createdAt ASC, id ASC`.
- Respeta el orden por `partitionKey`; una fila en backoff bloquea a las siguientes de su key.
- Reintenta 5 veces con backoff exponencial (2 s → 120 s) y al agotar publica en `<topic>.DLT` y
  marca `DEAD_LETTER`.
- No escribas un `KafkaTemplate.send` directo en el servicio de negocio.

### 4. Elegí bien la key

| Evento | Key |
|---|---|
| Parámetros | `param_key` |
| Auditoría | `actor_id` |
| Exportación | `requester_id` (el destinatario) |
| Riesgo | `student_id` |
| Aviso manual | `student_id` |

## Consumir

### 1. Listener por fuente

- Un consumidor por topic/familia en `<contexto>/consumers/`.
- `@KafkaListener` con el grupo que corresponda (`tema-12-backoffice-group` para ingesta).
- El listener recibe el **string crudo** y delega en un ingestor; no deserialices directo a una
  entidad.

### 2. Validá el sobre antes de procesar

Rechazá y derivá al DLT si:

- el JSON es inválido;
- falta `event_id`;
- `event_version` no es `1`;
- el payload no tiene los campos obligatorios.

### 3. Deduplicá

- Registrá `(event_id, consumer)` en `reporting.processed_event`.
- Si ya existe, **ignorá** el evento y no incrementes contadores.
- La entrega es at-least-once: el test tiene que cubrir el duplicado.

### 4. Guardá crudo y proyectá después

- Guardá el sobre en `reporting.ingested_event`, incrementá `ingestion_counter` y dejá que la
  proyección (`ReadModelProjector`, cada 60 s) actualice el read model.
- **No** actualices tablas de lectura directamente desde el listener salvo que la tarea lo pida.
- No ordenes por versión: cada evento es un hecho independiente.

### 5. DLT

- Un evento inválido va al DLT del topic de origen con el motivo, vía `DeadLetterPublisher`.
- No bloquees la partición reintentando un veneno.

### 6. Flags

- Si la fuente está detrás de un flag (`ingestion.sources.t0X.enabled`), el listener no se registra
  cuando está apagado. No fuerces el flag en código ni en un test de integración sin dejarlo
  explícito.

## Checklist de la tarea

- [ ] Payload en `snake_case` y sin PII innecesaria.
- [ ] Evento encolado en la misma transacción (`MANDATORY`).
- [ ] Topic y grupo existentes, no inventados.
- [ ] Key de partición correcta.
- [ ] Consumidor idempotente y con DLT.
- [ ] Test de publicación (outbox) y de consumo (incluido el duplicado).
- [ ] `docs/backend/docs/08-eventos-kafka.md` actualizado.

> Ver `rules/RULES-eventos.md`.
