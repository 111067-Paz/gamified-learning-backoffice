# SKILL — Auditoría administrativa

> La auditoría es **interna del Backoffice** (`GET /audit`) y, a la vez, un evento hacia T01
> (`identity.audit.events`). Las dos salen de la misma transacción.

## 1. ¿Esta acción se audita?

Sí, si es una mutación administrativa de gobernanza:

- cambio de parámetro global (`PARAMETER_CHANGED`);
- creación de una definición de parámetro (`PARAMETER_DEFINITION_CREATED`);
- cambio de un setting de sistema (`SYSTEM_SETTING_CHANGED`).

No se auditan lecturas, cálculos de reportes ni eventos de otros dominios.

## 2. Agregá la acción (si es nueva)

En `administration/services/audit/AuditActions`:

```java
/** An ADMIN changed the global repository integration. */
public static final String GIT_INTEGRATION_CHANGED = "GIT_INTEGRATION_CHANGED";
```

- El nombre es el **mismo** `event_type` del evento y el que se filtra en `GET /audit`.
- Si la entidad es nueva, agregala también en `AuditEntityTypes`.
- No reutilices una acción existente para otro cambio.

## 3. Publicá dentro de la transacción

`AdministrativeAuditPublisher.publish` exige `Propagation.MANDATORY` y una transacción de
**escritura**:

```java
administrativeAuditPublisher.publish(AdministrativeAuditEventDto.builder()
        .action(AuditActions.GIT_INTEGRATION_CHANGED)
        .target(AuditEntityTypes.GIT_INTEGRATION)
        .targetKey(integrationId)
        .oldValue(before)
        .newValue(after)
        .actorId(actorId)
        .actorRole(actorRole)
        .build());
```

- Llamalo desde el servicio, **no** desde el controller.
- `oldValue` es `null` en una creación; `newValue` es el estado resultante.
- Los mapas se sanitizan antes de salir: no metas tokens, claves de API ni PII.
- Si la transacción es `readOnly`, el publisher lanza `IllegalStateException`: no lo llames en una
  lectura.
- El outbox arma el sobre y lo publica en `identity.audit.events` con key `actor_id`.

## 4. Consulta (`GET /audit`)

- Rol: **ADMIN** únicamente.
- Filtros (`AuditQueryDto`): `resource` (clave del recurso), `actor_id`, `event_type` (uno o varios,
  separados por coma), `from` y `to` (ISO-8601, ambos inclusive), `limit` (1..100, 50 por defecto) y
  `offset`.
- Devuelve `{items, total, next_offset}`, más nuevo primero.
- Cada ítem: `event_id`, `event_type`, `occurred_at`, `correlation_id`, `actor_id`, `role`,
  `source`, `payload`, `entity_type`, `entity_key`, `summary_label`, `old_value`, `new_value`.
- El frontend usa `old_value`/`new_value` para el diff "Antes / Después"; no interpretes el
  `payload` crudo en la pantalla.
- Las exportaciones también se auditan (`REPORT_EXPORTED`, `ExportAuditor`): `PARAMETERS_AUDIT` y
  `USERS_AUDIT` (el PDF del historial de usuarios, `POST /audit/users/export`), entre otros tipos. El
  export de la auditoría de parámetros las deja fuera salvo que `event_type` las pida.

## 5. Tests

- Unitario del publisher: rechaza transacción read-only; valida campos obligatorios; sanitiza.
- Integración: el cambio de parámetro deja la fila de auditoría y el evento en el outbox.
- Integración de la query: filtros combinados, paginación y `403` para no-ADMIN.
- Si agregaste una acción: aparece en `GET /audit` con su `entity_type` y `summary_label`.

## 6. Checklist

- [ ] Acción y entidad declaradas en `AuditActions` / `AuditEntityTypes`.
- [ ] `publish` dentro de una transacción de escritura (`MANDATORY`).
- [ ] `old_value`/`new_value` sin secretos.
- [ ] `target_key` es la clave legible del recurso, no un UUID interno sin contexto.
- [ ] La query sigue siendo solo ADMIN.
- [ ] `docs/backend/docs/05-endpoints.md` y `07-seguridad.md` actualizados si cambió el contrato.
