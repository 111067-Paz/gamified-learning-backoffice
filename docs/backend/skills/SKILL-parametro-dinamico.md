# SKILL — Parámetros dinámicos

> El motor permite crear y validar parámetros desde la UI con metadatos en base, sin `switch` por
> clave en Java. Los **overrides por cohorte** los persiste T02; el Backoffice es dueño de la
> definición, el default y la validación.

## Modelo

| Tabla | Qué guarda |
|---|---|
| `administration.parameter_definition` | Metadatos: clave, tipo (`COURSE`/`SYSTEM`), `value_type`, reglas, default y micro dueño |
| `administration.parameter_capability` | Capacidades declaradas por otros micros (`PARAMETER_CATALOG_DECLARED`) y drift |
| `administration.global_parameter` | Valor vigente y versión |
| `administration.global_parameter_history` | Versión anterior de cada cambio |

Tipos de valor: `INTEGER`, `DECIMAL`, `BOOLEAN`, `STRING`, `OBJECT`, `ARRAY`.

## 1. Crear una definición

`POST /api/backoffice/parameters` (ADMIN):

```json
{
  "param_key": "PAR-28",
  "name": "Umbral de ejemplo",
  "description": "Qué controla y quién lo lee",
  "owner_microservice": "T03_CHALLENGES",
  "parameter_type": "COURSE",
  "value_type": "INTEGER",
  "validation_rules": { "min": 1, "max": 100 },
  "default_value": 10
}
```

- `param_key` solo admite letras, dígitos, punto, guion y guion bajo.
- `parameter_type`: `COURSE` (el default lo puede overridear T02 por cohorte) o `SYSTEM` (solo
  Backoffice; no viaja por `administration.events` como parámetro de curso).
- `owner_microservice` debe ser uno de los códigos soportados (`T01_USERS`, `T02_COURSES`,
  `T03_CHALLENGES`, `T05_PRACTICES`, `T07_LLM`, `T08_ACCOUNTING`, `T09_MARKET`, `T10_ROADMAP`,
  `T12_BACKOFFICE`).
- El alta emite `PARAMETER_DEFINITION_CREATED` por el outbox y deja auditoría.

## 2. Validar un valor sin persistir

`POST /api/backoffice/parameters/{key}/validate`:

```json
{ "value": 42 }
```

Devuelve `{ valid, errors, global_version }`. **No persiste ni emite eventos.** Solo acepta claves
`COURSE`; una clave `SYSTEM` responde `404`. Lo usa T02 antes de guardar un override.

## 3. Leer defaults de curso

- `GET /api/backoffice/parameters/course-defaults` → solo `parameter_type = COURSE`, con
  `parameter_type` y `constraints`.
- `GET /api/backoffice/parameters/course-defaults/{key}` → una clave; si es `SYSTEM`, `404`.

Es la fuente con la que T02 carga y reconcilia su caché. No devuelvas claves `SYSTEM` en este
endpoint.

## 4. Agregar una regla de validación

1. Implementá una `*ValidationStrategy` en `administration/services/impl/` para el `value_type` o la
   regla nueva.
2. Registrala en `ParameterValidationService` (la selección es por tipo/regla, no por `PAR-xx`).
3. Si la regla es específica de una clave histórica (por ejemplo PAR-14), mantené la clase de reglas
   (`Par14ToleranceRules`) y hacele un test propio.
4. Devolvé errores con `code` de `BackofficeErrorCode` y `params` útiles.
5. Tests: valor válido, límite inferior, límite superior, tipo incorrecto, JSON malformado y
   `null` cuando no se permite.

## 5. Cambiar un valor global

`PUT /api/backoffice/parameters/{key}` con `Idempotency-Key`:

- Solo `ADMIN`.
- Crea una versión nueva, escribe historial, emite `GLOBAL_CONFIGURATION_CHANGED` y
  `PARAMETER_CHANGED` (auditoría) en la misma transacción.
- **No** recalcula historia (regla de no retroactividad).
- Un reintento con la misma `Idempotency-Key` devuelve el resultado anterior, no duplica.

## 6. Parámetros de sistema (`SYS-*`)

- `GET /api/backoffice/system-settings` (`isAuthenticated()`).
- `PUT /api/backoffice/system-settings/{key}` (ADMIN), con auditoría
  `SYSTEM_SETTING_CHANGED`.
- `value` es `TEXT`; `value_type` (`TEXT`/`JSON`) indica cómo devolverlo.
- No los mezcles con `parameter_definition` ni con `administration.events`.

## 7. Checklist

- [ ] `snake_case` en el request/response.
- [ ] `parameter_type` correcto (`COURSE` vs `SYSTEM`).
- [ ] Validación por estrategia, sin `switch` por clave.
- [ ] `default_value` compatible con `value_type` y `validation_rules`.
- [ ] Si siembra: `global_parameter` + `global_parameter_history` en la misma migración.
- [ ] Tests de la estrategia y del endpoint (`400`, `404` de `SYSTEM` en course-defaults).
- [ ] `docs/backend/docs/04-modelo-datos.md` y `05-endpoints.md` actualizados.

## Estado del catálogo al 02/11/2026

- `GET /parameters` omite PAR-26: SYS-06 es la superficie de edición. La lectura/escritura
  por clave, historial y eventos de PAR-26 se conservan.
- `GET /parameters` y `GET /parameters/{key}/history` sin `page` ni `size` responden el arreglo
  completo de siempre; con `page` o `size` responden el sobre
  `{content, page, size, total_elements, total_pages}`. Query `page`
  (desde 0, 0..1000000) y `size` (1..100; por defecto 100 en `/parameters`, 10 en el historial);
  fuera de rango o no numérico da `400` `application/problem+json`. Orden fijo: `/parameters` por
  `key` ascendente, historial por `version` descendente. Una página fuera de rango trae `content`
  vacío con los totales reales. Quien migra al sobre lee `content` y, si `total_pages > 1`, recorre
  las páginas. `/llm/models`, `/llm/providers` y `/llm/provider-credentials` responden el sobre
  siempre (10 por defecto).
- PAR-09 admite 1..10 niveles consecutivos y exige el primero en 0 XP (RF-NIV-04).
- El owner vigente de T08 es `T08_ACCOUNTING` (V55). T09 admite `market-service` y
  `tema-09-market-service` como producers (V52).
- SYS-08 es el favicon institucional: JSON `null` o data URL base64 SVG/PNG/ICO/WebP ≤ 512 KiB.
- `DELETE /parameters/{key}` está integrado (#288, #292) y elimina el **override de la organización
  activa**, no el parámetro del catálogo. Si la clave es una definición `org.*` de la organización,
  la deprecia; una clave de plataforma sin override responde `403` y cualquier otra sin override,
  `409` (#311). `PUT` también escribe el override. Ambos exigen contexto de organización
  (`X-Organization-Id`) y el permiso `backoffice.parameters.write`; el catálogo compartido no se
  escribe desde una organización.
- Las lecturas por clave aceptan `backoffice.parameter.read` (persona) o `ROLE_MS` con
  `backoffice.parameters.read` (servicio). `GET /parameters/course-defaults?status=` filtra por
  estado (`ACTIVE`, `DEPRECATED` o `ALL`; #296). `POST /parameters/{key}/validate` toma la
  organización del override del contexto de la persona o, para un servicio, del query
  `organization_id` (#298).
- El consumidor del catálogo está encendido por defecto en `.tpi/platform`; el default de la
  aplicación sigue apagado. Verificar configuración efectiva y la respuesta de
  `GET /parameters/capabilities?owner=T08_ACCOUNTING` antes de afirmar disponibilidad.
