# Riesgo por cohorte (HU11) — reglas y read model

> Tarea: **#307** (documentación) · Historia: **HU11 #25** · Fuente: `docs/sprint02/tareas-sprint2.md` §6.1 ·
> Código: #303/#304 (Team Member 05) · #305 (Team Member 02) · #306 (Team Member 06) · #308 (Team Member 01).
> **Estado:** implementado y en `develop` (27/10/2026, `303c837a`; el RLS de estas tablas pasó a
> organización y curso en V150, ver [04](04-modelo-datos.md)). Las migraciones `V19` y `V20` están
> aplicadas; este documento describe el comportamiento real del read model y de la regla.

## Objetivo

Documentar las **reglas de riesgo** y el **esquema del read model por cohorte** que alimentan el
panel del docente (HU12), la alerta `STUDENT_AT_HIGH_RISK` (HU12 #312) y los reportes. El riesgo se
calcula **por cohorte** sobre el read model de `reporting`, con **RLS por curso** (V20).

## Regla de riesgo (se evalúa en este orden; gana la primera que aplica)

| Orden | Estado | Condición |
|---|---|---|
| 1 | **RED** | inactividad **> 10** días **o** (≥ 3 desafíos evaluados **y** reprobación **> 60 %**) **o** vidas agotadas (flag) |
| 2 | **YELLOW** | inactividad **5–10** días **o** (≥ 3 desafíos evaluados **y** reprobación **40–60 %**) |
| 3 | **GREEN** | (≥ 3 desafíos evaluados **y** aprobación **≥ 70 %**) **o** (< 3 desafíos evaluados: las tasas no se evalúan) |
| 4 | **YELLOW** | **R-1:** cualquier otro caso (≥ 3 desafíos evaluados con aprobación < 70 % y reprobación < 40 %) |

### Decisiones del grupo (29/09)

- **R-1 — el hueco va a YELLOW.** El caso de la regla de Taiga que quedaba sin clasificar
  (aprobación 60–70 % con menos de 5 días de inactividad) se clasifica **YELLOW**: se prefiere
  avisar de más.
- **R-2 — mínimo 3 desafíos evaluados.** Con menos de 3 **no se calculan las tasas** (ni para bajar
  a RED/YELLOW ni como requisito de GREEN): el estado sale solo de la inactividad y de las vidas, y
  el panel muestra el factor **"muestra insuficiente"**. Así un alumno que reprobó su único desafío
  no queda en rojo.

### Configuración tipada (`reporting.risk.*`)

Umbrales en `@ConfigurationProperties("reporting.risk")`, **no** en PAR:

| Propiedad | Valor |
|---|---|
| `red-inactivity-days` | 10 |
| `yellow-inactivity-days` | 5 |
| `red-failure-rate` | 60 |
| `yellow-failure-rate` | 40 |
| `green-approval-rate` | 70 |
| `min-attempts` | 3 |
| `lives-exhausted.enabled` | false |

## Casos de prueba de la regla (#306)

Los 12 casos (valores límite + decisiones) que cubre la suite de `#306`:

| Caso | Desafíos evaluados | Aprobación / reprobación | Inactividad | Esperado |
|---|---:|---|---:|---|
| Límite de inactividad RED | 5 | 80 % / 20 % | 10 → 11 días | YELLOW → **RED** |
| Límite de inactividad YELLOW | 5 | 80 % / 20 % | 4 → 5 días | GREEN → **YELLOW** |
| Límite de reprobación RED | 100 | 40 % / 60 % → 39 % / 61 % | 1 día | YELLOW → **RED** |
| Límite de reprobación YELLOW | 100 | 61 % / 39 % → 60 % / 40 % | 1 día | YELLOW (R-1) → **YELLOW** (regla) |
| Límite de aprobación GREEN | 100 | 69 % / 31 % → 70 % / 30 % | 1 día | YELLOW (R-1) → **GREEN** |
| R-1 | 3 (2 aprobados) | 67 % / 33 % | 2 días | **YELLOW** |
| R-2 bajo el mínimo | 2 (0 aprobados) | 0 % / 100 % | 1 día | **GREEN** + "muestra insuficiente" |
| R-2 en el mínimo | 3 (1 aprobado) | 33 % / 67 % | 1 día | **RED** |
| Precedencia | 10 (9 aprobados) | 90 % / 10 % | 14 días | **RED** (la inactividad gana) |
| Escenario 1 de Taiga | 5 | 40 % / 60 % | 14 días | **RED** |
| Escenario 2 de Taiga | 5 | 80 % / 20 % | 7 días | **YELLOW** |
| Escenario 3 de Taiga | 5 | 80 % / 20 % | 1 día | **GREEN** |

### Tasas por desafío (V30, fila 49 del cierre del Sprint 2)

US-11 pide la tasa de reprobación **de desafíos**, y el PRD (RF-DES-07) da un desafío por fallado
recién al agotar los reintentos. Desde V30 las tasas se calculan sobre los **desafíos evaluados**:

- **Aprobado:** algún intento salió `APPROVED`.
- **Reprobado:** falló el último intento permitido (`result.lastAttempt`, o `attemptNumber >= maxAttempts`)
  y ninguno aprobó. Una aprobación posterior lo pasa a aprobado.
- **En curso:** reprobó con intentos disponibles. No entra en las tasas ni en el mínimo de R-2.
- Los desafíos `LIVES` y `LLM` no tienen límite de intentos y nunca se evalúan.

Cambiaron de base el semáforo, la tasa de aprobación del panel (`course_approval_rate`) y la alerta
`FAILURE_RATE`. Las columnas `attempts`, `passed` y `failed` siguen contando **intentos**: las usan el
`failedAttemptsRate` de `STUDENT_AT_HIGH_RISK` (contrato con T11) y la exportación CSV. Los conteos por
desafío están en `challenges_passed` y `challenges_failed`. La propiedad sigue llamándose
`min-attempts`, pero cuenta desafíos evaluados. V30 reprocesa todos los eventos guardados con la regla nueva.

## Read model de cohorte (V19, esquema `reporting`)

Migración `V19__reporting_cohort_read_model.sql` (#303, teammate): único `(course_id, student_id)`,
índices por `course_id` y `(course_id, risk_level)`. Los tipos y restricciones definitivos están en
la migración; acá se resume la estructura.

### `cohort_roster`

| Columna | Descripción |
|---|---|
| `course_id` | curso de la cohorte (clave con `student_id`) |
| `student_id` | alumno del padrón (T02 `ROSTER_UPDATED`) |
| `enrolled_at` | momento de inscripción |
| `source` | origen del padrón |

### `student_activity_summary`

| Columna | Descripción |
|---|---|
| `course_id`, `student_id` | clave única (cohorte + alumno) |
| `last_activity_at` | último evento de actividad |
| `attempts`, `passed`, `failed` | contadores de desafíos (T03) |
| `lives_exhausted` | flag de vidas agotadas (T10, detrás de flag) |
| `risk_level` | `RED` / `YELLOW` / `GREEN` |
| `risk_factors` | factores que dispararon el estado (muestra insuficiente, inactividad, tasas, vidas) |
| `risk_computed_at` | instante del recálculo |
| `previous_risk_level` | estado anterior (para la transición a RED) |

## Ciclo de vida y consumo

1. **Proyector (#305, teammate):** lee `reporting.ingested_event` (T03 `CHALLENGE_COMPLETED`,
   T02 `ROSTER_UPDATED` desde `courses.events`; T05/T10 detrás de flag), idempotente, con
   checkpoint, cada **60 s** (`reporting.projection.fixed-delay-ms`), siempre por debajo de PAR-23.
   Además hay un **refresco periódico de riesgo** por curso cada 60 min
   (`reporting.projection.risk-refresh-ms`): es el único camino que mueve a RED a un alumno
   inactivo sin eventos nuevos.
2. **Clasificador (#304, teammate):** puro (sin Spring), recalcula `risk_level` con la regla de arriba;
   umbrales de `reporting.risk.*`; el factor "vidas agotadas" detrás de
   `reporting.risk.lives-exhausted.enabled=false`.
3. **RLS (#311, Máximo):** `V20` con `ENABLE` **y** `FORCE ROW LEVEL SECURITY`; `TenantContext`
   (`SET LOCAL app.current_course`); guardia anti-comparación.
   - **Requisito de rol de aplicación:** `ENABLE` + `FORCE` no protegen si la app se conecta como
     superusuario (el default `postgres` en dev, prod y compose ignora RLS siempre). La aplicación
     debe conectarse con un **rol sin `SUPERUSER` ni `BYPASSRLS`**; `FORCE` solo alcanza al dueño de
     la tabla. Los tests de RLS deben correr con ese rol (el usuario por defecto de Testcontainers es
     superusuario y no ejercitaría la política).
   - El **ADMIN** ve todo con `app.current_course = 'ALL'` (ver `docs/02-arquitectura.md`).
4. **Panel (#310, teammate) / semáforo FE (#313, Luciano):**
   `GET /api/backoffice/reports/courses/{courseId}/teacher` con alumnos, semáforo (color + texto),
   factores y "muestra insuficiente"; `DataFreshnessDto`; < 2 s.
5. **Alerta (#312, teammate):** `STUDENT_AT_HIGH_RISK` por `DomainEventOutbox` **solo en la transición
   a RED** (misma transacción que el recálculo) a `notifications.events`, con partition key
   `course_id`.
   - **Contrato implementado** (contratos-kafka v8): `course_id`, `student_id`, `risk_score`,
     `risk_level: "HIGH"`, `inactivity_days`, `failed_attempts_rate` (**fracción 0–1**),
     `risk_factors[]`, `recommended_action` y `occurred_at`.
   - `risk_level` viaja como `HIGH`, no como `RED`: el `RED`/`YELLOW`/`GREEN` es el vocabulario
     interno del read model.
   - `recommended_action` mantiene `@JsonAlias("suggested_action")` para no romper con
     productores/consumidores que usen el nombre anterior.
   - La escala quedó resuelta: `failed_attempts_rate` va en fracción y los umbrales de
     `reporting.risk.*` se comparan internamente en porcentaje, normalizando antes de comparar.

> **Sin padrón (T02) no se ven los inactivos que nunca actuaron:** sin eventos no hay fila. El
> padrón de T02 es ruta crítica (§3 del plan).

## Referencias

- Plan del Sprint 2: `docs/sprint02/tareas-sprint2.md` §6.1 · `docs/sprint02/correcciones-propuesta.md`
  · `docs/sprint02/revision-pr.md`.
- Taiga: #303, #304, #305, #306, #307, #308, #310, #311, #312, #313.
- Contrato del evento: `docs/Contracts/CONTRATOS_JSON.md` §2.3 y `docs/Contracts/CONTRATOS_T11_SOLICITUD.md`.

## Vidas actuales en el panel (HU24, C3-03, V51)

El saldo actual vive en `reporting.student_lives_balance`, separado de
`student_activity_summary.lives_exhausted` (contador histórico). La clave es
`(course_id, student_id)`, con `ENABLE` y `FORCE ROW LEVEL SECURITY`.
`LivesAwareTeacherPanelService` completa `StudentActivitySummaryDto.current_lives` solo en el
panel por curso; sin saldo válido devuelve `null`. Un saldo de 0 es real. El saldo puede superar
`lives_config.max_lives` cuando PAR-12 baja; no se recorta ni se restan vidas reservadas.

- Eventos: `LIFE_CREDITED` / `LIFE_DEBITED` de T08 copian `current_lives` y su timestamp.
  Entre eventos gana el más reciente; un evento gana sobre cualquier siembra.
- Siembra: consulta por alumno a `lives-availability` de T08 en segundo plano, sin bloquear el
  panel. Lo sembrado se observa en el próximo refresco. Orígenes: `EVENT`, `SEED`,
  `NO_ACCOUNT`, `LOOKUP_FAILED`.
- Flags independientes: `INGESTION_T08_ENABLED` (eventos; apagado por defecto en la aplicación y
  encendido en el perfil `prod`) y `REPORTING_T08_LIVES_ENABLED` (REST; apagado por defecto). La
  siembra necesita `accounting.account.read` en plataforma; declararlo en `tpi-integration.yml` no
  confirma el grant efectivo.
- Este saldo no modifica por sí solo las reglas ni el flag
  `reporting.risk.lives-exhausted.enabled` del semáforo.

La PR #262 se integró el 24/10. Su descripción conserva referencias iniciales a V49; el archivo
que existe en `develop` es `V51__reporting_student_lives_balance.sql`.

## Agregación de riesgo de plataforma (B3)

`GET /reports/platform/overview` cuenta inscripciones por nivel: un mismo alumno en dos cursos
cuenta dos veces para riesgo. La actividad cuenta alumnos distintos. Con menos alumnos que
PAR-18, riesgo/actividad/aprobación se suprimen con `INSUFFICIENT_SAMPLE`; sin base de cálculo,
`NO_DATA`. Son agregados para ADMIN, sin identidades. No equivalen al panel docente global
de #290 (`/reports/platform/teacher`), ya integrado en `develop` el 30/10.
