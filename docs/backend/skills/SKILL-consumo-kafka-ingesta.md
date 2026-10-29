# SKILL — Consumir un topic nuevo (ingesta)

> El Backoffice **consume** eventos de otros temas y los guarda crudos en `reporting`. No es dueño
> de esos dominios ni publica en sus topics.

## 1. Confirmá el contrato y el flag

- Topic exacto, productor, formato del payload y `event_type`s relevantes.
- Grupo: `tema-12-backoffice-group` (no inventes otro).
- **Toda fuente nueva nace apagada** detrás de un flag
  `ingestion.sources.t0X.enabled=${INGESTION_T0X_ENABLED:false}`.
- Los topics y sus `.DLT` los provee T11: no los crees.

## 2. Agregá las propiedades

En `application.properties`:

```properties
ingestion.sources.t0x.enabled=${INGESTION_T0X_ENABLED:false}
ingestion.topics.t0x-events=${INGESTION_T0X_EVENTS_TOPIC:t0x.events}
```

Si el contrato todavía no cerró, deja el flag apagado y documentá por qué.

## 3. Escribí el consumer

En `reporting/consumers/`:

```java
@Component
@ConditionalOnProperty(name = "ingestion.sources.t0x.enabled", havingValue = "true")
@RequiredArgsConstructor
public class T0xEventConsumer {

    static final String SOURCE_TEAM = "T0X";
    static final String CONSUMER_NAME = "t0x-events-consumer";
    static final Set<String> EVENT_TYPES = Set.of("EVENTO_RELEVANTE");

    private final RawEnvelopeIngestor rawEnvelopeIngestor;

    @KafkaListener(
            topics = "${ingestion.topics.t0x-events}",
            groupId = "${ingestion.consumer.group-id}")
    @Transactional
    public void onEvent(ConsumerRecord<String, String> record) {
        rawEnvelopeIngestor.ingest(record, SOURCE_TEAM, CONSUMER_NAME, EVENT_TYPES);
    }
}
```

- Recibí `ConsumerRecord<String, String>`: el sobre se valida antes de deserializar.
- Si la fuente manda varios `event_type`, usá la lista blanca; el resto se ignora sin contarse como
  error.
- No escribas lógica de negocio en el consumer: delegá en el ingestor.

## 4. Qué hace `RawEnvelopeIngestor`

1. Valida el sobre de seis campos (`event_id`, `event_type`, `event_version`, `timestamp`,
   `producer`, `payload`).
2. Deduplica por `(event_id, consumer)` en `reporting.processed_event`.
3. Guarda el crudo en `reporting.ingested_event`.
4. Incrementa `reporting.ingestion_counter` (procesados, duplicados, DLT).
5. Si el evento es inválido, lo manda al DLT del topic de origen con el motivo.

No dupliques esos pasos en tu consumer.

## 5. Proyección (si alimenta el read model)

- Si el evento debe verse en reportes, agregá el caso en `ReadModelProjector` / el agregador
  correspondiente.
- Respetá el checkpoint (`projection_checkpoint`) y la idempotencia.
- La proyección corre cada 60 s; no la dispares desde el listener.
- Si el evento puede mover el riesgo, revisá `risk-refresh-ms` y la transición a RED.

## 6. Pruebas

- Unitario del consumer: sobre válido, sobre inválido → DLT, evento duplicado → ignorado.
- Integración con `KafkaContainer` y `@Testcontainers(disabledWithoutDocker = true)`.
- Test de que el flag apagado **no registra** el listener (contexto sin el bean).

## 7. Cierre

- Actualizá `docs/backend/docs/08-eventos-kafka.md` (tabla de consumo, grupo, flags).
- Actualizá la tabla de flags en `09-despliegue.md`.
- Si cambió la frescura de una fuente, revisá `source_contract` y
  `GET /api/backoffice/reports/contracts`.
- `./mvnw verify` en verde.

## Anti-patrones

- Consumir un topic de otro dominio y escribir en su base.
- Deserializar directo a una entidad JPA.
- Ordenar por `event_version` en la ingesta.
- Reintentar infinitamente un evento veneno (va al DLT).
- Encender el flag en código o en un test sin dejarlo explícito.
