# 14 — Avances y pendientes del Backend

> **Corte histórico:** 27/10/2026, `develop` en `303c837a`. Este capítulo conserva ese registro
> y no es la guía vigente: las cifras y los pendientes de abajo describen el corte, no el
> `develop` actual. El estado vigente (31/10/2026, `3a11c314`) está en los capítulos 01 a 12 y
> la evolución posterior al corte, en [Evolución posterior al corte](#evolución-posterior-al-corte-2831-10).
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
[Evolución posterior al corte](#evolución-posterior-al-corte-2831-10).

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

## Evolución posterior al corte (28–31/10)

`develop` pasó de `303c837a` a `3a11c314`. Estado verificado el 31/10/2026 contra el árbol y la
API de GitHub. Un merge acredita código integrado, no un despliegue.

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
llegó por la #292; los estados nuevos de KPIs y la ingesta de cierre de la #243 **no** están en
`develop` (`CsatKpiDto` conserva sus flags). La #232 no es evidencia de que falte el aislamiento.

**Pendientes al 31/10.**

| Pendiente | Estado |
|---|---|
| [#301](https://github.com/111067-Paz/gamified-learning-backoffice/pull/301), `notice_dispatch` por organización | PR abierta hacia `develop` |
| [#302](https://github.com/111067-Paz/gamified-learning-backoffice/pull/302), reintentos y DLT en los listeners | PR abierta hacia `develop` |
| [#303](https://github.com/111067-Paz/gamified-learning-backoffice/pull/303), duración sostenida de umbrales (H-10) | PR abierta; la issue [#282](https://github.com/111067-Paz/gamified-learning-backoffice/issues/282) sigue abierta |
| [#254](https://github.com/111067-Paz/gamified-learning-backoffice/issues/254), nombres en exportaciones | Issue abierta; `NoOpExportNameResolver` sigue conectado |
| Backfill de organización para una base con reporting poblado | Requiere un mapping aprobado; V150 y V154 no lo hacen |
| `authz.mode` | `off` por defecto; el paso a `shadow` y `on` se decide por entorno |

Las migraciones de #301, #302 y #303 no están cerradas: recalcular versiones después de cada merge.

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

- **Vidas T08:** la implementación está mergeada, pero ambos flags siguen en `false` por defecto.
  El grant `accounting.account.read`, conectividad y datos se comprueban en el entorno.
  `current_lives = null` no significa saldo cero.
- **Catálogo:** la plantilla de plataforma lo enciende; confirmar entorno efectivo, ACL/topics,
  offsets, `catalog_version`, `rejected` y `drift`. No asegurar que todos los micros publican
  o aplican parámetros por tener el consumidor implementado.
- **Scoring T07:** el acuerdo está en
  [CONTRATOS_T07_RESPUESTA, §7](../../Contracts/CONTRATOS_T07_RESPUESTA.md);
  la ingesta sigue opt-in. No convertir el estado histórico de `source_contract` en una
  certificación de despliegue.
- **Dashboards externos:** E1 quedó documentado en #287, pero el registro no acredita su
  implementación por Engine. Siguen preguntas sobre alumnos sin intentos, cohortes de más de
  200 y estadísticas combinadas; ver
  [contratos de dashboards](../../Contracts/dashboards/dashboards-issues-borrador.md).
  Los agregados de otros equipos conservan su seguimiento propio.
- **Análisis histórico de T07:** el capítulo 13 mantiene explícito su SHA de referencia
  (`df0acd9`); no se revalidó el código actual de ese repo en esta actualización.

## Secuencia para mantener la documentación

1. Revisar y mergear esta actualización del repo a `develop`, la última de la cola documental.
2. Cuando se integren las PR pendientes (#301, #302, #303), actualizar los capítulos afectados y
   mover su fila de pendiente a implementado, con evidencia del merge y recalculando las
   versiones de migración.
3. Después de que esta PR documental esté en `develop`, actualizar Skill Hub por pedido del
   usuario, usando el SHA integrado como fuente. En esta etapa no se modifica ni se propone
   ninguna revisión en Skill Hub.

Los procedimientos `docs/backend/skills/` son documentación versionada del repo; actualizar
esos archivos no publica cambios en Skill Hub.

## Validación de esta actualización

Lectura estática de controllers, DTOs, servicios, configuración, migraciones y tests; revisión
de PRs/compare en GitHub e integridad de enlaces de documentación. No se ejecutan Maven,
builds, tests de aplicación ni escenarios contra el entorno desplegado. Los resultados de
pruebas citados en las PR originales no se atribuyen a esta revisión.
