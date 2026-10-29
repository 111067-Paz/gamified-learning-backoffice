# Calibración del evaluador (HU07) — algoritmo, PAR-14 y recalibración

> Tarea: **#286** (documentación) · Historia: **HU07 #29** · Autor: Team Member 07 (Grupo 06, Tema 12).
> **Cómo se verificó:** lectura del código de T07 (`tpi-llm`, rama `develop` @ `df0acd9`) y de este
> repo, el 06/10/2026 y revisado el 07/10/2026. **No se ejecutó nada contra un T07
> levantado**: lo que sigue describe lo que dice el código, no un comportamiento observado en
> ejecución.
>
> **Vigencia (23/10/2026).** El análisis de T07 sigue anclado en `df0acd9`: si T07 avanzó, los
> puntos abiertos del §7 pueden estar resueltos. Del lado del Backoffice sí se actualizó esta
> revisión a `develop` (motor dinámico de parámetros y contrato RFC 9457). Las brechas marcadas
> como abiertas siguen abiertas salvo que se indique lo contrario.

## Resumen

- **T07 (`tpi-llm`) calibra y decide el veredicto.** El Backoffice no calcula errores ni invoca LLMs:
  es una fachada ADMIN sobre T07.
- **El Backoffice administra PAR-14** (tolerancia de calibración): la valida, la versiona y publica
  sus cambios.
- **Brecha actual:** T07 decide con dos umbrales **fijos en su código (5 y 10)** y no lee PAR-14.
  Hoy, cambiar PAR-14 **no cambia el veredicto**.
- **No existe detección de deriva (drift)** en T07. Lo que existe es recalibración programada y
  vencimiento de calibraciones (§4).

## 1. Algoritmo de evaluación de una corrida (lo ejecuta T07)

T07 hace evaluar al modelo cada caso del golden set y compara sus puntajes con los del docente.
La corrida se resume en dos magnitudes:

| Magnitud | Cómo se calcula | Umbral en T07 |
|---|---|---|
| `mae_final` | Promedio, sobre los casos, de `\|nota final humana − nota final del modelo\|`. La nota final de un caso es la suma ponderada de sus dimensiones (`peso / 100`). Redondeo `HALF_UP` a 4 decimales | `MAX_MAE = 5` |
| `max_individual_error` | Máximo de `\|modelo − humano\|` sobre **toda dimensión de todo caso** (entero) | `MAX_INDIVIDUAL_ERROR = 10` |

**Veredicto:** la corrida aprueba si `mae_final <= 5` **y** `max_individual_error <= 10`. Las dos
comparaciones son inclusivas (un valor igual al umbral aprueba).

`dimension_errors` (mapa con `AUTONOMY`, `CLARITY`, `PROGRESSION`, `COMPLIANCE`, `EFFICIENCY`, 4
decimales) es **informativo**: sale solo en el detalle de la corrida y **no tiene umbral**. No hay
ninguna regla sobre el promedio de una dimensión.

### Ejemplo

Dos casos, cinco dimensiones. Los puntajes y los pesos (20 cada una) son ilustrativos; los pesos
reales los define la rúbrica de T07.

| Caso | Fuente | AUT | CLA | PRO | COM | EFF | Nota final |
|---|---|---|---|---|---|---|---|
| 1 | Humano | 80 | 70 | 90 | 60 | 75 | 75,0 |
| 1 | Modelo | 84 | 66 | 90 | 71 | 75 | 77,2 |
| 2 | Humano | 60 | 80 | 70 | 90 | 50 | 70,0 |
| 2 | Modelo | 55 | 80 | 78 | 90 | 50 | 70,6 |

- Error de nota final: caso 1 = `|75,0 − 77,2|` = 2,2; caso 2 = `|70,0 − 70,6|` = 0,6.
- `mae_final` = (2,2 + 0,6) / 2 = **1,4000** → cumple (`<= 5`).
- `max_individual_error` = **11** (caso 1, `COMPLIANCE`: `|71 − 60|`) → no cumple (`<= 10`).
- **Veredicto: no aprueba.** Los errores se compensan dentro de la nota final (por eso el MAE es
  bajo), pero un único puntaje desviado alcanza para reprobar la corrida.

Si en el caso 1 el modelo hubiera puesto 70 en `COMPLIANCE`: nota final 77,0, `mae_final` = 1,3000,
`max_individual_error` = 10 → **aprueba** (el borde es inclusivo).

### Efecto al terminar una corrida institucional (`PLATFORM`)

- El `POST` calibra el ***calibration target***: el modelo que eligió el ADMIN o, si no eligió
  otro desde la última activación, **el propio modelo activo** (la activación deja al modelo
  activado como target, y `ACTIVE` también se puede elegir). Si no hay target, el `POST` se
  rechaza.
- **Si la corrida aprueba, T07 activa ese modelo sin intervención del ADMIN.** El ejecutor llama a
  la activación apenas cierra la corrida (`RealCalibrationExecutor.execute` →
  `settlePlatformOutcome` → `ProviderCredentialRepository.activate`). Esa activación:
  - baja a `CANDIDATE` al modelo que estaba `ACTIVE`;
  - pasa a `ACTIVE` al modelo calibrado solo si es un candidato vigente (`CANDIDATE`, con slot, sin
    archivar) y **ya respondió en el chat de prueba** (`chat_verified_at`);
  - **no consulta corridas**: alcanza con la corrida institucional aprobada, no se exige una de
    curso;
  - **no avisa a nadie**: no emite el aviso SSE `active-model` (solo lo dispara la activación
    manual) ni ningún evento de Kafka.
- **Si no aprueba o falla**, T07 le quita la marca de *calibration target*
  (`excludeFromCalibrationTarget`); su `evaluator_state` no cambia.
- **Si el modelo calibrado era el activo:** al aprobar, la misma activación lo baja a `CANDIDATE` y
  lo vuelve a subir a `ACTIVE`; al no aprobar o fallar, pierde la marca de target y **sigue
  `ACTIVE`**.

**"Doble evidencia".** `CalibrationRunRepository.doubleEvidence` (una corrida `PLATFORM` y una
`COURSE`, ambas `PASSED`) existe, pero **no tiene llamadores en el código de producción**: solo lo
usa un test de integración. El plan de T07 la prevé como condición para activar
(`plan-calibracion-real-y-activacion-par14.md`: el plan figura como "Pendiente de implementación"
y la doble evidencia es su §3.2); el código de hoy no la aplica, ni en la activación automática ni en la manual
(`POST …/admin/evaluator-models/{id}/activate`, que llama al mismo `activate` y tampoco mira
corridas).

**Caso borde: aprueba pero no se activa.** Elegir un modelo para calibrar no exige que haya pasado
el chat de prueba. Si la corrida aprueba y la activación se rechaza por ese motivo, según el código:
la corrida queda `PASSED` (el `fail` posterior solo actúa sobre corridas `RUNNING`), el modelo
pierde la marca de *calibration target* y el que estaba `ACTIVE` ya fue bajado a `CANDIDATE` (no se
encontró `@Transactional` en ese camino), con lo que **no queda ningún modelo activo**. Es lectura
de código, sin reproducir (§7).

## 2. PAR-14 — tolerancia de calibración (lo administra el Backoffice)

| Aspecto | Valor |
|---|---|
| Forma | `{"average": 5, "dimension": 10}` (objeto JSON) |
| Seed | V2 lo sembró como `{"promedio": 5, "dimension": 10}`; **V24 renombró `promedio` → `average`** y subió la versión |
| Validación al editar | Objeto con `average` y `dimension` numéricos y `0 < average <= dimension <= 100`. Si no cumple: `400` con `ProblemDetail` (`application/problem+json`, `code` de validación) |
| Quién lo cambia | Solo `ADMIN` (`PUT /api/backoffice/parameters/PAR-14`, con `Idempotency-Key`) |
| Quién lo lee | `ADMIN`, `PROFESSOR`, o un servicio (`MS`) con el scope `backoffice.parameters.read` |
| Evento al cambiar | `GLOBAL_CONFIGURATION_CHANGED` en `administration.events`, por Outbox en la misma transacción; payload con `param_key`, `value`, `version`, `old_value`, `new_value`, `changed_by` y `changed_at` (detalle en `docs/Contracts/CONTRATOS_JSON.md` §2.1) |

### Correspondencia de las claves

| Clave de PAR-14 | Magnitud de T07 | Constante de T07 |
|---|---|---|
| `average` | `mae_final` | `MAX_MAE` |
| `dimension` | `max_individual_error` | `MAX_INDIVIDUAL_ERROR` |

**El nombre `dimension` es ambiguo.** Se puede leer como "error promedio de una dimensión", pero lo
que T07 limita es el **error individual máximo**: el peor puntaje de cualquier dimensión en
cualquier caso. `PARAMETROS.md` lo describe como "±10 por dimensión", que admite las dos lecturas.
Esta correspondencia es la lectura del grupo a partir del código; T07 no la tiene escrita, porque
no usa PAR-14.

### Brecha actual: PAR-14 no llega al veredicto

- En T07 los umbrales son constantes de `CalibrationMetrics`. No hay cliente HTTP de T07 hacia el
  Backoffice para leer parámetros.
- El Backoffice sí cumple su parte: guarda, valida, versiona y publica PAR-14.
- Mientras PAR-14 valga `{5, 10}` (el valor sembrado), ambos lados coinciden y la brecha no se nota.

**Consecuencia para la pantalla.** El `state` de una corrida viene de T07 y la tolerancia mostrada
viene de PAR-14; si el ADMIN edita PAR-14, pueden contradecirse:

| PAR-14 editado a | Corrida | T07 responde | Lo que esperaría quien mira la tolerancia |
|---|---|---|---|
| `{"average": 3, "dimension": 6}` | `mae_final` = 4 | `PASSED` | reprobada |
| `{"average": 8, "dimension": 15}` | `mae_final` = 6 | `FAILED` | aprobada |

Regla para la interfaz: **el `state` de T07 manda**; el Backoffice no recalcula el veredicto. La
tolerancia de PAR-14 no debe presentarse como el criterio con el que se juzgó la corrida.

Además, la validación del Backoffice acepta valores que T07 no contempla (decimales, hasta 100),
mientras que las constantes de T07 son enteras.

**Qué hace falta para cerrarla.** Que T07 lea PAR-14 (lectura por REST e invalidación por el evento
de cambio) en lugar de las constantes. Es una decisión de contrato con T07 y no se resuelve desde
este repo. Acordado por escrito el 06/10 (PR #102 de este repo); la diferencia con el código de T07
está pendiente de repreguntar en `tpi-llm#92`.

## 3. Estados de una corrida

Valores posibles: `QUEUED`, `RUNNING`, `PASSED`, `FAILED`, `CANCELLED`, `EXPIRED`. Solo una corrida
`PASSED` puede pasar a `EXPIRED`.

**Cómo leer un `FAILED`** — cubre dos casos distintos:

| Caso | `failure_code` | `mae_final` / `max_individual_error` | Qué significa |
|---|---|---|---|
| Fuera de tolerancia | ausente | presentes | El modelo se evaluó y no cumplió los umbrales |
| Error técnico | presente | ausentes | La corrida no llegó a medir |

Valores de `failure_code`: `MALFORMED_MODEL_RESPONSE`, `PROVIDER_RATE_LIMIT`, `PROVIDER_UNAVAILABLE`,
`PROVIDER_CONNECTION_FAILED`, `CALIBRATION_EXECUTION_FAILED`. Un error técnico no dice nada sobre
la calidad del modelo. En ambos casos T07 le quita al modelo la marca de *calibration target* (§1),
así que para reintentar hay que volver a elegirlo.

**Cómo leer un `EXPIRED`** — la corrida había aprobado y dejó de ser válida. `expiration_reason`:

| Valor | Motivo |
|---|---|
| `NEW_RUBRIC_VERSION` | Se publicó una nueva versión de la rúbrica |
| `NEW_GOLDEN_SET_VERSION` | Se publicó una nueva versión del golden set |
| `TIME_LIMIT_EXCEEDED` | Se superó el plazo de vigencia (`expiration_days`) |

`EXPIRED` no indica que el modelo haya empeorado: indica que la evidencia de calibración quedó
vieja.

## 4. "Reglas de drift": qué existe y qué no

**No existe detección de deriva en T07.** El concepto no aparece en su código (cero ocurrencias de
"drift"; "deriva" solo como verbo, fuera de la calibración). Ningún proceso compara el desempeño
de un modelo aprobado contra la tolerancia a lo largo del tiempo ni conmuta a un modelo de reserva
por ese motivo.

Lo que sí existe:

| Mecanismo | Qué hace | Alcance |
|---|---|---|
| Recalibración mensual | `RecalibrationScheduler` (cron diario 03:00) llama a `RecalibrationTriggerService`, que encola corridas `reason = 'MONTHLY'` para calibraciones activas con más de un mes | **Solo corridas de curso**, no institucionales |
| Recalibración por cambio de modelo | Encola corridas `reason = 'MODEL_CHANGED'` | Solo corridas de curso; **no se encontró quién lo invoca** |
| Vencimiento | `CalibrationExpirationService` pasa una corrida `PASSED` a `EXPIRED` por nueva rúbrica, nuevo golden set o límite de tiempo | Para el perfil institucional, `expiration_days` existe en la base pero no se expone ni se configura por API |

Fuera de alcance o solo propuesto:

- Los eventos `MODEL_CHANGED`, `CALIBRATION_APPROVED`, `CALIBRATION_OUT_OF_TOLERANCE`,
  `CALIBRATION_ACTIVATED` y `CALIBRATION_SUSPENDED`: T07 acordó publicarlos en `llm.events` (06/10,
  PR #102); en `df0acd9` todavía **no tienen publicador**, y la activación automática no emite ni
  el aviso SSE (§1). El acuerdo ubica `MODEL_CHANGED` en la activación manual
  (`POST /admin/evaluator-models/{id}/activate`): conectado solo ahí, una activación por corrida
  institucional quedaría sin evento.
- **PAR-15** (recalibración periódica; en este repo vale `"mensual"`) no tiene referencias en el
  código de T07: la periodicidad mensual está fija en T07.
- El Backoffice no detecta deriva, no conmuta modelos y no emite eventos de modelos.

En la interfaz, la palabra "deriva" no debe usarse como si fuera un estado que T07 informa. Lo que
se puede mostrar es el `state` de la última corrida y, si venció, su `expiration_reason`.

## 5. Fachadas del Backoffice

Todas son ADMIN y cuelgan de `/api/backoffice/llm`:

| Fachada | PR |
|---|---|
| Perfil institucional: `GET /golden-set/profile` | En `develop` |
| Corridas de calibración (HU06, #3539): `GET` y `POST /golden-set/runs`, `GET /golden-set/runs/{runId}` | #130, mergeada en `develop` |
| Estado del modelo activo (HU07, #4547): `GET /models/active/calibration` | #138, mergeada en `develop` |

## 6. Fuentes

**T07** (`tpi-llm` @ `df0acd9`, rutas relativas a `app/src/main/`):

| Qué | Dónde |
|---|---|
| Umbrales fijos | `java/.../llm/domain/CalibrationMetrics.java:14` (`MAX_MAE = 5`), `:17` (`MAX_INDIVIDUAL_ERROR = 10`) |
| Regla del veredicto | `CalibrationMetrics.java:54-57` y `158-161` |
| Activación al aprobar una corrida `PLATFORM` | `java/.../llm/application/service/RealCalibrationExecutor.java:128` y `:234-241` |
| Qué exige y qué hace la activación | `java/.../llm/adapter/out/persistence/ProviderCredentialRepository.java:256-269` |
| Quita de la marca de *calibration target* | `ProviderCredentialRepository.java:245-250`; se invoca en `RealCalibrationExecutor.java:135` y `:239` |
| Elección del candidato (no exige chat de prueba) | `ProviderCredentialRepository.java:230-240` |
| Activación manual | `java/.../llm/adapter/in/web/ProviderCredentialController.java:422-431` |
| El `POST` de corridas toma el *calibration target* | `java/.../llm/adapter/in/web/InstitutionalCalibrationController.java:96-100` (institucional) y `CalibrationRunController.java:84-91` (curso); consulta en `ProviderCredentialRepository.java:201-209` |
| Aviso SSE `active-model`, solo en la activación manual | `java/.../llm/adapter/in/web/EvaluatorModelEvents.java:36-40`; único llamador en `ProviderCredentialController.java:429` |
| `MODEL_CHANGED` sin publicador | Únicas apariciones: `java/.../llm/application/service/RecalibrationTriggerService.java:48` y `:52` (`reason` de una corrida) y `resources/db/migration/V2__golden_set_calibration_domain.sql:135`. `CALIBRATION_APPROVED`, `_OUT_OF_TOLERANCE`, `_ACTIVATED` y `_SUSPENDED`: cero apariciones |
| "Doble evidencia" sin llamadores | `java/.../llm/adapter/out/persistence/CalibrationRunRepository.java:670-682`; único uso en `app/src/test/.../it/CalibrationPersistenceIT.java` |
| `fail` solo sobre corridas `RUNNING` | `CalibrationRunRepository.java:629-637` |
| Plan de T07 con la doble evidencia | `docs/03-capacidades-de-ia/golden-set-y-calibracion/plan-calibracion-real-y-activacion-par14.md` §3.2 (ruta desde la raíz de `tpi-llm`) |
| Recalibración | `RecalibrationScheduler`, `RecalibrationTriggerService` |
| Vencimiento | `CalibrationExpirationService` |

**Backoffice** (este repo):

| Qué | Dónde |
|---|---|
| Seed original (`promedio`) | `src/main/resources/db/migration/V2__global_parameter.sql:33` |
| Tipo `OBJECT`, consumidor T07 | `src/main/resources/db/migration/V8__global_parameter_registry_metadata.sql:21` |
| Renombre a `average` | `src/main/resources/db/migration/V24__global_parameter_skillhub_alignment.sql:7-18` |
| Regla de validación | `administration/services/impl/Par14ToleranceRules.java` (tope 100: `ValueRulesSupport.java`) |
| Despacho de la regla | `administration/services/impl/ParameterValueRules.java`; se aplica en `GlobalParameterServiceImpl` y, desde el motor dinámico, en `ParameterValidationServiceImpl` con las estrategias por tipo |
| Escritura solo ADMIN / lectores | `administration/controllers/ParameterController.java`; `configs/security/SecurityExpressions.java` |
| Evento y Outbox | `administration/services/impl/ParameterChangeRecorderImpl.java`, invocado desde `GlobalParameterServiceImpl` |
| Fachada del perfil | `administration/controllers/llm/calibration/LlmCalibrationProfileController.java:33-34` |
| Fachada de corridas | `administration/controllers/llm/calibration/LlmCalibrationRunController.java:41-42`, `:54-55` y `:67-68` |
| Fachada del modelo activo | `administration/controllers/llm/calibration/LlmActiveCalibrationController.java:32-33` |
| PAR-15 = `"mensual"` | `src/main/resources/db/migration/V2__global_parameter.sql:34` |
| Eventos acordados con T07 | `docs/Contracts/CONTRATOS_T07_SOLICITUD.md:113-116` |

## 7. Puntos abiertos

1. **¿T07 va a leer PAR-14?** T07 lo acordó por escrito (PR #102), pero su código usa constantes;
   falta repreguntar la diferencia en `tpi-llm#92`. Hasta entonces vale la brecha del §2.
2. **Semántica de `dimension`.** Si T07 adopta PAR-14, confirmar que `dimension` es el error
   individual máximo y no un promedio por dimensión; evaluar renombrar la clave.
3. **Tipos y rango.** El Backoffice acepta decimales y hasta 100; T07 usa enteros. Acordar el
   dominio válido.
4. **Recalibración institucional.** Hoy la recalibración mensual cubre solo corridas de curso. No
   está definido si el perfil institucional debe recalibrarse ni cómo se configura su
   `expiration_days`.
5. **PAR-15.** Lo sembramos y lo publicamos, pero T07 no lo usa. Definir si T07 lo lee o si el
   parámetro queda sin consumidor.
6. **Disparador `MODEL_CHANGED`.** Sin llamador encontrado en T07: confirmar con T07 si es código
   pendiente de conectar.
7. **Eventos de calibración.** `CALIBRATION_OUT_OF_TOLERANCE` y afines están acordados (PR #102)
   pero todavía no se publican; hasta entonces el Backoffice no puede alertar por evento.
8. **Cómo calcula T07 cada valor de `dimension_errors`.** No se relevó la fórmula; solo que es
   informativo.
9. **Condición de activación.** El plan de T07 pide doble evidencia (institucional y de curso) y
   el código activa con la corrida institucional sola (§1). Confirmar con T07 cuál es la regla
   vigente.
10. **Corrida aprobada sin activación.** Confirmar con T07 el caso borde del §1 (candidato sin chat
    de prueba: corrida `PASSED` y ningún modelo `ACTIVE`).
11. **`MODEL_CHANGED` en la activación automática.** El acuerdo lo ubica en la activación manual;
    la que dispara una corrida institucional aprobada no pasa por ese endpoint (§1, §4). Confirmar
    con T07 que el evento salga también de ese camino.
12. **Verificación en ejecución.** Todo lo anterior es lectura de código; falta contrastarlo con un
    T07 levantado.
