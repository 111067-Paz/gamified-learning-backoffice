# 14 — Avances y pendientes del Backend

> **Corte histórico:** 27/10/2026, `develop` en `303c837a`. Este capítulo conserva ese registro
> y no es la guía vigente: las cifras y los pendientes de abajo describen el corte, no el
> `develop` actual. El estado vigente (02/11/2026, `cc5c1dfb`) está en los capítulos 01 a 12 y
> la evolución posterior al corte, en [Evolución posterior al corte](#evolución-posterior-al-corte)
> (28 a 31/10) y [Segunda tanda posterior al corte](#segunda-tanda-posterior-al-corte) (31/10 a 02/11).
> **Actualización general anterior:** [PR #261](https://github.com/111067-Paz/gamified-learning-backoffice/pull/261),
> integrada el 24/10; los capítulos describían el código del 23/10 (`b59b61eb`).
> Este registro distingue código integrado, PR sin merge, contrato y verificación del entorno.
> No representa el estado de las tarjetas de Taiga ni certifica un despliegue.

## Cuánto avanzó desde la actualización general

Entre el merge de #261 y el corte se integraron **22 PRs**, con **76 commits** y
**189 archivos cambiados**. Incluyen funcionalidades, correcciones, tests y documentación;
no son 22 funcionalidades nuevas ni un porcentaje de cumplimiento.

El inventario de ese corte tenía **49 migraciones hasta V56**, **28 tablas** (12 en
`administration`, 16 en `reporting`) y **28 controladores / 71 operaciones** contando
`/ping` (27 / 70 sin ping). Los alias no se cuentan como operaciones separadas.
V49 no existe: la migración de vidas quedó como V51.

Fuentes: [comparación desde #261](https://github.com/111067-Paz/gamified-learning-backoffice/compare/9c3fc76a2aa0f806745a218b39672de67045cf2b...303c837a0a483e427bd4505268a5daa37d3923e6),
[árbol del corte](https://github.com/111067-Paz/gamified-learning-backoffice/tree/303c837a0a483e427bd4505268a5daa37d3923e6).

## Avances integrados y cobertura documental

Algunos cambios ya tenían notas puntuales en endpoints, contratos o despliegue. Esta actualización
completa overview, arquitectura, modelo de datos, módulos, reglas, procedimientos y planificación;
conserva esas notas y corrige los inventarios que seguían anclados al 23/10.

| Frente | Implementado en `develop` | Evidencia | Documentación actualizada |
|---|---|---|---|
| Resumen global B3 | `GET /reports/platform/overview`, ADMIN; riesgo por inscripción, actividad por alumno, aprobación por desafío y alertas; estados y muestra PAR-18 | [#260](https://github.com/111067-Paz/gamified-learning-backoffice/pull/260), [#279](https://github.com/111067-Paz/gamified-learning-backoffice/pull/279) | 01, 03, 05, 07, 11, 12 |
| Vidas del panel por curso | `current_lives` nullable, tabla V51 con RLS; eventos de T08 y siembra REST en segundo plano, flags independientes | [#262](https://github.com/111067-Paz/gamified-learning-backoffice/pull/262) | 01..09, 11, 12 |
| Período de reportes | El motor lee min/default/max de SYS-05 en cada pedido; tests de ese hallazgo habilitados | [#264](https://github.com/111067-Paz/gamified-learning-backoffice/pull/264) | 05, procedimiento de reportes |
| Parámetros y catálogo | PAR-09 admite 1..10 niveles y primer nivel en 0 XP; PAR-26 sale del listado y conserva acceso por clave; T09 acepta su producer real; T08 pasa a `T08_ACCOUNTING` | [#265](https://github.com/111067-Paz/gamified-learning-backoffice/pull/265), [#267](https://github.com/111067-Paz/gamified-learning-backoffice/pull/267), [#269](https://github.com/111067-Paz/gamified-learning-backoffice/pull/269), [#277](https://github.com/111067-Paz/gamified-learning-backoffice/pull/277) | 01, 03, 04, 05, 08, procedimiento de parámetros |
| Activación del catálogo | Default `true` en plantilla de plataforma, `false` en aplicación; configuración por entorno | [#283](https://github.com/111067-Paz/gamified-learning-backoffice/pull/283), [#285](https://github.com/111067-Paz/gamified-learning-backoffice/pull/285) | 08, 09, procedimiento de parámetros |
| Sistema | SYS-08 favicon nullable y validación; V53 | [#268](https://github.com/111067-Paz/gamified-learning-backoffice/pull/268), [#273](https://github.com/111067-Paz/gamified-learning-backoffice/pull/273) | 01, 03, 04, 05, 10, 11 |
| Alertas | Paginación en servidor, rutas ADMIN `/page` y docente `/paged`, conteos y baja lógica V56; historial conservado | [#270](https://github.com/111067-Paz/gamified-learning-backoffice/pull/270), [#271](https://github.com/111067-Paz/gamified-learning-backoffice/pull/271), [#275](https://github.com/111067-Paz/gamified-learning-backoffice/pull/275), [#278](https://github.com/111067-Paz/gamified-learning-backoffice/pull/278), [#286](https://github.com/111067-Paz/gamified-learning-backoffice/pull/286) | 01, 03, 04, 05, 07, 09, 11, invariantes |
| Git global | Verificación de instalación por Prácticos, binding del ID al state y callback compartido que reenvía estados ajenos a Cursos | [#274](https://github.com/111067-Paz/gamified-learning-backoffice/pull/274), [#281](https://github.com/111067-Paz/gamified-learning-backoffice/pull/281) | 01, 05, 07, 09, 11 |

Otras tres PRs integradas son documentales: [#259](https://github.com/111067-Paz/gamified-learning-backoffice/pull/259)
alinea el catálogo con Kafka v11, [#280](https://github.com/111067-Paz/gamified-learning-backoffice/pull/280)
registra el scoring de T07, y [#287](https://github.com/111067-Paz/gamified-learning-backoffice/pull/287)
registra E1 con Engine. Un contrato documentado no acredita que el productor esté implementado,
que el flag esté activo ni que exista un E2E satisfactorio.

## Implementaciones pendientes en este corte (27/10, histórico)

Las filas de #232, #288, #290 y #289 ya no son pendientes en `develop`; ver
[Evolución posterior al corte](#evolución-posterior-al-corte) y la
[segunda tanda](#segunda-tanda-posterior-al-corte).

| Pendiente | Estado y evidencia | Qué falta |
|---|---|---|
| Multi-organización y permisos | [PR #232 abierta](https://github.com/111067-Paz/gamified-learning-backoffice/pull/232) hacia `develop` | Integrar aislamiento por organización y permisos; no describir V150, `X-Organization-Id` o `@RequirePermission` como vigentes. El resumen B3 sigue solo ADMIN |
| Estados nuevos de KPIs, NPS/participación e ingesta de cierre | [PR #243 abierta](https://github.com/111067-Paz/gamified-learning-backoffice/pull/243), con base en la rama de #232; #266 se integró en esa rama, no en `develop` | Integración de esa cadena, contrato productor de Cursos y validación E2E; `CsatKpiDto` vigente todavía conserva sus flags sin el nuevo `status` |
| Edición integral y baja lógica de parámetros | [PR #288 abierta](https://github.com/111067-Paz/gamified-learning-backoffice/pull/288) | Merge y validación de edición de nombre/descripción y `DELETE /parameters/{key}`. Hoy el PUT cambia valor y motivo |
| Panel docente de toda la plataforma | [PR #290 abierta](https://github.com/111067-Paz/gamified-learning-backoffice/pull/290) | Merge del endpoint `/reports/platform/teacher`; el resumen B3 ya disponible no devuelve la lista docente de alumnos |
| Duración sostenida de alertas (H-10) | [Issue #282](https://github.com/111067-Paz/gamified-learning-backoffice/issues/282); `AlertEvaluationEngine.handleBreach` crea la alerta inmediatamente | Ventana persistente por umbral/curso, reinicio por recuperación/cambio y pruebas temporales. `duration_minutes` se copia a la alerta, pero no demora su creación |
| Nombres en exportaciones | [Issue #254](https://github.com/111067-Paz/gamified-learning-backoffice/issues/254); `NoOpExportNameResolver` sigue conectado | Adaptador de nombres de alumnos/cursos/autores y habilitar su IT. Se mantienen etiquetas neutras, sin UUID visibles |
| Deriva del modelo (US-07) | Límite de dominio registrado en 10/11/13 | El monitor pertenece a T07; consumir scoring no equivale a implementar un monitor de deriva en Backoffice |
| Release 2.1.0 | [PR #289 abierta](https://github.com/111067-Paz/gamified-learning-backoffice/pull/289) hacia `main` | Aprobación/publicación por el flujo de release; no inferir imagen publicada desde los merges a `develop` |

Esta tabla reúne pendientes confirmados por el relevamiento; no reemplaza el backlog completo
ni asigna tareas a otros integrantes.

## Evolución posterior al corte

Del 28 al 31/10, `develop` pasó de `303c837a` a `3a11c314`. Estado verificado el 31/10/2026 contra
el árbol y la API de GitHub. Un merge acredita código integrado, no un despliegue. La tanda
siguiente está en [Segunda tanda posterior al corte](#segunda-tanda-posterior-al-corte).

| Frente | Qué quedó en `develop` | PR | Migración |
|---|---|---|---|
| Parámetros | Edición integral y `DELETE` del override de la organización | [#288](https://github.com/111067-Paz/gamified-learning-backoffice/pull/288) (28/10) | — |
| Organización y permisos | `X-Organization-Id`, `@RequirePermission` con 18 códigos `backoffice.*`, overrides por organización, RLS por organización y curso, auditoría por organización | [#292](https://github.com/111067-Paz/gamified-learning-backoffice/pull/292) (28/10) | V150, V151, V153, V154 |
| Panel docente de plataforma | `GET /reports/platform/teacher` | [#290](https://github.com/111067-Paz/gamified-learning-backoffice/pull/290) (30/10) | — |
| Monitor de ingesta | `/reports/ingestion/overview`, `/failures`, `/history`, `/history/{id}`; fallos por registro sin payload | [#294](https://github.com/111067-Paz/gamified-learning-backoffice/pull/294) (30/10) | V155 |
| Umbrales | Tope del 100% en indicadores porcentuales | [#295](https://github.com/111067-Paz/gamified-learning-backoffice/pull/295) (30/10) | — |
| Parámetros de curso | Filtro por estado en `course-defaults`; aserción de organización de un servicio en `validate` | [#296](https://github.com/111067-Paz/gamified-learning-backoffice/pull/296), [#298](https://github.com/111067-Paz/gamified-learning-backoffice/pull/298) (30/10) | — |
| Reportes | Export de métricas dinámicas con los datos reales de la corrida | [#297](https://github.com/111067-Paz/gamified-learning-backoffice/pull/297) (30/10) | V156 |
| Ingesta | Registra la causa del rechazo por organización y omite los eventos globales del catálogo | [#300](https://github.com/111067-Paz/gamified-learning-backoffice/pull/300) (30/10) | — |
| Git | Integración por organización; callback con tenant del flujo persistido; tablas `*_legacy` | [#299](https://github.com/111067-Paz/gamified-learning-backoffice/pull/299) (30/10) | V157 |
| Estabilización 2.1.0 | Port selectivo al `develop` organizacional; creación con `persist` (409 en la carrera), Notify comprueba la organización antes de la alerta | [#305](https://github.com/111067-Paz/gamified-learning-backoffice/pull/305) (31/10) | — |
| Release | `release/2.1.0` integrada en `main` | [#289](https://github.com/111067-Paz/gamified-learning-backoffice/pull/289) (29/10) | — |

**Cierres sin merge.** La #232 y la #243 están cerradas, no integradas. El alcance de la #232
llegó por la #292. Los estados nuevos de KPIs y la ingesta de cierre de la #243 no estaban en
`develop` al 31/10 (`CsatKpiDto` conservaba sus flags); después llegaron por la #307 (V162), y el
contrato de Cursos quedó acordado con la #324 (V170); ver la segunda tanda. La #232 no es evidencia
de que falte el aislamiento.

**Pendientes al 31/10 (histórico).** Eran las PR abiertas [#301](https://github.com/111067-Paz/gamified-learning-backoffice/pull/301)
(`notice_dispatch` por organización), [#302](https://github.com/111067-Paz/gamified-learning-backoffice/pull/302)
(reintentos y DLT en los listeners) y [#303](https://github.com/111067-Paz/gamified-learning-backoffice/pull/303)
(duración sostenida de umbrales, H-10). Las tres se integraron entre el 01 y el 02/11; los
pendientes que siguen vigentes están en la segunda tanda.

## Segunda tanda posterior al corte

`develop` pasó de `3a11c314` a `cc5c1dfb` (31/10 a 02/11): 22 PRs integradas. Estado verificado el
02/11/2026 contra el árbol, las migraciones y la API de GitHub. Un merge acredita código
integrado, no un despliegue.

| Frente | Qué quedó en `develop` | PR | Migración |
|---|---|---|---|
| Encuestas y KPIs | `CsatKpiDto` con `status`, `nps` y `participation`; ingesta del resumen cerrado de encuestas de Cursos; NPS por curso | [#307](https://github.com/111067-Paz/gamified-learning-backoffice/pull/307) | V162 |
| Encuestas en el constructor | Las cuatro métricas de encuesta en el constructor dinámico y en su export; contrato de Cursos (T02) en `AGREED` | [#324](https://github.com/111067-Paz/gamified-learning-backoffice/pull/324) | V170 |
| Parámetros por organización | Definiciones `org.*` propias de la organización, `scope` `PLATFORM`/`ORGANIZATION`, lectura efectiva (`/effective`) | [#311](https://github.com/111067-Paz/gamified-learning-backoffice/pull/311) | V166, V167 |
| Parámetros | Metadata sincronizada en el update y baja lógica; los deprecados vuelven al catálogo de la organización con su estado real | [#309](https://github.com/111067-Paz/gamified-learning-backoffice/pull/309), [#322](https://github.com/111067-Paz/gamified-learning-backoffice/pull/322) | — |
| Sistema | SYS-01 admite portugués | [#306](https://github.com/111067-Paz/gamified-learning-backoffice/pull/306) | — |
| Organización | Registro de la organización atestiguada por el Gateway | [#308](https://github.com/111067-Paz/gamified-learning-backoffice/pull/308) | — |
| Avisos | `organization_id` en `notice_dispatch` y clave de idempotencia por organización | [#301](https://github.com/111067-Paz/gamified-learning-backoffice/pull/301) | V164 |
| Kafka | Reintentos y DLT en los listeners; lock por réplica en las tareas programadas | [#302](https://github.com/111067-Paz/gamified-learning-backoffice/pull/302) | V169 |
| Alertas | Duración sostenida por umbral y curso; resolver solo alertas de la organización del pedido | [#303](https://github.com/111067-Paz/gamified-learning-backoffice/pull/303), [#310](https://github.com/111067-Paz/gamified-learning-backoffice/pull/310) | V168 |
| Ingesta | `roadmap.events` de T10; T07, T08 y T05 encendidas en el perfil `prod`; búsqueda legible y orden por columna en el monitor | [#312](https://github.com/111067-Paz/gamified-learning-backoffice/pull/312), [#314](https://github.com/111067-Paz/gamified-learning-backoffice/pull/314), [#321](https://github.com/111067-Paz/gamified-learning-backoffice/pull/321), [#315](https://github.com/111067-Paz/gamified-learning-backoffice/pull/315) | — |
| Pertenencia docente | Registra el curso del profesor cuando T02 confirma su membresía | [#320](https://github.com/111067-Paz/gamified-learning-backoffice/pull/320) | — |
| Auditoría y salud | Búsqueda libre y orden en `GET /audit`; `/reports/health/freshness` acotado a la organización del pedido | [#317](https://github.com/111067-Paz/gamified-learning-backoffice/pull/317), [#327](https://github.com/111067-Paz/gamified-learning-backoffice/pull/327) | — |
| Operación y calidad | Access log de management sin `/dev/management_stdout`; comentarios que PMD marcaba por tamaño | [#326](https://github.com/111067-Paz/gamified-learning-backoffice/pull/326), [#328](https://github.com/111067-Paz/gamified-learning-backoffice/pull/328) | — |
| Tests y contratos | Tests de agregados de encuestas (#316); puntos abiertos de E1 cerrados con las respuestas de Engine (#319, documental) | [#316](https://github.com/111067-Paz/gamified-learning-backoffice/pull/316), [#319](https://github.com/111067-Paz/gamified-learning-backoffice/pull/319) | — |

Inventario de `cc5c1dfb`: **63 migraciones hasta V170**, **41 tablas** (20 en `administration` y 21
en `reporting`) y **30 controladores / 79 operaciones** contando `/ping` (29 / 78 sin ping). Las
dos operaciones nuevas son `GET /parameters/{key}/effective` y
`GET /parameters/course-defaults/effective`. `@RequirePermission` sigue en 27 de 30 controladores.

**Pendientes al 02/11.**

| Pendiente | Estado |
|---|---|
| [#323](https://github.com/111067-Paz/gamified-learning-backoffice/pull/323), límites del período SYS-05 en plantillas y auditoría | PR abierta hacia `develop`; no agrega migraciones |
| [#282](https://github.com/111067-Paz/gamified-learning-backoffice/issues/282), duración sostenida de alertas | La #303 está integrada y la issue sigue abierta en GitHub: reconciliar el seguimiento |
| [#254](https://github.com/111067-Paz/gamified-learning-backoffice/issues/254), nombres en exportaciones | Issue abierta; `NoOpExportNameResolver` sigue conectado |
| Backfill de organización para una base con datos | Requiere un mapping aprobado; V150, V154 y V164 no lo hacen |
| `authz.mode` | `off` por defecto; el paso a `shadow` y `on` se decide por entorno |
| Migraciones y flags en los entornos | Que V162, V164 y V166..V170 estén aplicadas y que `prod` tenga las ingestas encendidas se comprueba por entorno |

La próxima versión libre de Flyway es V171; si otra PR la reserva, recalcular después de cada merge.

## Issues abiertas que requieren reconciliar seguimiento y código

- **#252 (SYS-05):** ya tiene solución integrada en #264 y la issue se cerró después del corte.
  Al 27/10 seguía abierta y no se presentaba como implementación faltante.
- **#253 (enteros):** `GlobalParameterServiceImpl.update` obtiene `value_type` de la definición y
  llama a `ParameterValueRules.normalize(key, valueType, value)`; el normalizador ya trata
  `INTEGER`. Sin embargo, `ParameterValidationIntegrationTest.update_wholeDecimalOnInteger_isStoredAsInteger`
  sigue `@Disabled` con el motivo anterior. Falta reconciliar el test y la issue; este
  relevamiento no ejecutó el caso ni lo marca validado.
- **Lectura de settings:** el controller usa `isAuthenticated()`; la documentación anterior
  la limitaba a ADMIN/PROFESSOR/MS con scope. Se corrige el texto: GESTOR/STUDENT también
  pueden leerlos, sin ampliar su acceso a reportes o gestión.
- **#223 (monitor de ingesta):** `IngestedEventDto` ya expone `course_id` y `scope`, pero no
  `challenge_id`. La descripción de la issue quedó parcialmente superada; falta confirmar
  el alcance restante y su aceptación.
- **#276 y #272:** las correcciones de mapping/paginación y expectativas de SYS-08 entraron
  en #278 y #273. Su estado administrativo no es evidencia de una falla actual.

Fuentes de código: [normalización](../../../src/main/java/ar/edu/utn/frc/tup/p4/administration/services/impl/ParameterValueRules.java),
[IT pendiente](../../../src/test/java/ar/edu/utn/frc/tup/p4/administration/controllers/ParameterValidationIntegrationTest.java),
[monitor](../../../src/main/java/ar/edu/utn/frc/tup/p4/reporting/dtos/ingestion/IngestedEventDto.java),
[motor de alertas](../../../src/main/java/ar/edu/utn/frc/tup/p4/reporting/services/impl/AlertEvaluationEngine.java),
[resolver de nombres](../../../src/main/java/ar/edu/utn/frc/tup/p4/reporting/services/impl/NoOpExportNameResolver.java).

## Contratos, activación y validación del entorno

- **Vidas T08:** la implementación está mergeada. Los eventos de T08 (`INGESTION_T08_ENABLED`) vienen
  encendidos en el perfil `prod` desde la #314; la siembra REST (`REPORTING_T08_LIVES_ENABLED`)
  sigue en `false` por defecto. El grant `accounting.account.read`, conectividad y datos se
  comprueban en el entorno.
  `current_lives = null` no significa saldo cero.
- **Catálogo:** la plantilla de plataforma lo enciende; confirmar entorno efectivo, ACL/topics,
  offsets, `catalog_version`, `rejected` y `drift`. No asegurar que todos los micros publican
  o aplican parámetros por tener el consumidor implementado.
- **Scoring T07:** el acuerdo está en
  [CONTRATOS_T07_RESPUESTA, §7](../../Contracts/CONTRATOS_T07_RESPUESTA.md);
  la ingesta de T07 viene encendida en el perfil `prod` desde la #314 y sigue apagada por defecto
  en la aplicación. No convertir el estado de `source_contract` en una certificación de despliegue
  ni de un E2E.
- **Dashboards externos:** E1 quedó documentado en #287, pero el registro no acredita su
  implementación por Engine. Siguen preguntas sobre alumnos sin intentos, cohortes de más de
  200 y estadísticas combinadas; ver
  [contratos de dashboards](../../Contracts/dashboards/dashboards-issues-borrador.md).
  Los agregados de otros equipos conservan su seguimiento propio.
- **Análisis histórico de T07:** el capítulo 13 mantiene explícito su SHA de referencia
  (`df0acd9`); no se revalidó el código actual de ese repo en esta actualización.

## Secuencia para mantener la documentación

1. Revisar y mergear esta actualización del repo a `develop`. Las PR #301, #302 y #303 que
   precedían a esta en la cola ya están integradas y reflejadas arriba.
2. Cuando se integre la #323 o cualquier otra PR con cambios funcionales o migraciones, actualizar
   los capítulos afectados y mover su fila de pendiente a implementado, con evidencia del merge y
   recalculando las versiones de migración.
3. Después de que esta PR documental esté en `develop`, actualizar Skill Hub por pedido del
   usuario, usando el SHA integrado como fuente. En esta etapa no se modifica ni se propone
   ninguna revisión en Skill Hub.

Los procedimientos `docs/backend/skills/` son documentación versionada del repo; actualizar
esos archivos no publica cambios en Skill Hub.

## Validación de esta actualización

Lectura estática de controllers, DTOs, servicios, configuración, migraciones y tests; revisión
de PRs/compare en GitHub e integridad de enlaces de documentación. El inventario del 02/11
(controladores, operaciones, migraciones y tablas) se recontó sobre el árbol de `cc5c1dfb` con el
mismo método que reprodujo las cifras del 31/10. No se ejecutan Maven,
builds, tests de aplicación ni escenarios contra el entorno desplegado. Los resultados de
pruebas citados en las PR originales no se atribuyen a esta revisión.
