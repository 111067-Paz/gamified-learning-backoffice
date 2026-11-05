# RULES — Eventos (Kafka)

> Fuente de verdad del contrato: `docs/backend/docs/08-eventos-kafka.md`.

1. **Envelope obligatorio de seis campos:** `event_id`, `event_type`, `event_version`,
   `timestamp`, `producer`, `payload`. `event_version` es siempre `1` (versión del esquema).
2. **`snake_case` en todo el evento**, incluidas las claves del payload. El código Java sigue en
   `camelCase` con `@JsonProperty`.
3. **Transactional Outbox obligatorio.** La entidad de negocio, el historial, el evento de dominio
   y la auditoría se escriben en la **misma transacción** en `administration.outbox_message`.
   Prohibido publicar a Kafka después del commit sin outbox.
4. **La key es la partición.** Para parámetros, `param_key`; para auditoría, `actor_id`; para
   `notifications.events`, el destinatario del aviso: `requester_id` en exportaciones y `student_id`
   en riesgo y avisos manuales (#182). El orden solo se garantiza por key.
5. **Topics existentes, no inventados.** El Backoffice **publica** en:
   - `administration.events`: `GLOBAL_CONFIGURATION_CHANGED`, `PARAMETER_DEFINITION_CREATED`
   - `identity.audit.events`: `PARAMETER_CHANGED`, `SYSTEM_SETTING_CHANGED`
   - `notifications.events`: `EXPORT_READY`, `STUDENT_AT_HIGH_RISK`,
     `MANUAL_STUDENT_NOTICE_REQUESTED`

   **Consume** `challenges.events`, `courses.events`, `accounting.events`, `roadmap.events`,
   `llm.events` y el catálogo declarado en los topics de dominio. Los topics y sus `.DLT` los
   provee **T11**; ningún grupo crea topics.
6. **Grupos fijos:** `tema-12-backoffice-group` para la ingesta y
   `tema-12-backoffice-catalog-group` para el catálogo. No los cambies sin coordinar offsets.
7. **Idempotencia en consumo:** registrar `(event_id, consumer)` en `reporting.processed_event` y
   **descartar duplicados**. La entrega es at-least-once.
8. **La ingesta no ordena por versión.** Cada evento es un hecho independiente; descartar uno
   "viejo" perdería un intento real. El orden por versión solo aplica a parámetros: se descarta un
   `payload.version` menor o igual al último aplicado para esa key.
9. **DLT:** un evento con JSON inválido, sin `event_id`, con `event_version` distinto de `1` o con
   payload incompleto va al DLT del topic de origen con el motivo. Nunca bloquea la partición.
10. **Reintentos del publisher:** 5, backoff exponencial de 2 s a 120 s; al agotar, `<topic>.DLT` y
    estado `DEAD_LETTER`. Si el DLT falla, la fila queda en backoff y no se pierde.
11. **No reenvíes credenciales ni PII innecesaria.** Solo IDs, valores de negocio y metadatos.
    Los valores sensibles se sanitizan antes de ir al outbox de auditoría.
12. **El `event_type` y el payload son contrato:** cambiarlos rompe consumidores. Un cambio aditivo
    se hace sin subir `event_version`; uno incompatible exige coordinar y versionar.
13. **Los flags de fuente importan.** Si `ingestion.sources.t0X.enabled` está apagado, el listener
    no se registra y los eventos no se ingieren ni se cuentan. No los enciendas en código.
