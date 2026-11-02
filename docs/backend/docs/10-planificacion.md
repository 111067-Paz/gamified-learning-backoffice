# 10 — Planificación, sprints y estado del backlog

> Estado al 27/10/2026 (`303c837a`), con la deuda actualizada al 31/10. La planificación **viva** no está en este archivo: está en `docs/Task/`
> (Sprint 1), `docs/sprint02/` (Sprint 2) y `docs/sprint03/` (Sprint 3), más las tarjetas de
> Taiga. Acá queda el mapa: qué se planificó, qué se entregó y dónde está el detalle.

## Fuentes de verdad

| Documento | Qué contiene |
|---|---|
| `docs/Task/tareas-sprint1.md` | Plan del Sprint 1: alcance, cargas, revisión cruzada |
| `docs/Task/dev-N.md` | Tareas individuales por integrante |
| `docs/sprint02/tareas-sprint2.md` | Plan del Sprint 2 (historias de arrastre + reporting) |
| `docs/sprint03/00-LEEME.md` | Índice del paquete de planificación del Sprint 3 |
| `docs/sprint03/plan-sprint3-historias-de-usuario.md` | Plan canónico del S3: 8 slices, CA y DoD |
| `docs/sprint03/distribucion-sprint3.md` | Dueño por slice y revisión cruzada |
| `docs/sprint03/matriz-contratos-sprint3.md` | Contratos pendientes con T01/T02/T03/T08/T10/T11 |
| Taiga | Estado real de cada tarjeta (lo mueve cada dueño, no un agente) |

## Estructura del backlog

**2 temas estratégicos → 5 épicas → 14 historias de usuario** originales, más las historias
agregadas en S2 y S3 (reportes dinámicos, parámetros dinámicos, settings de sistema, auditoría
con diff, monitoreo de ingesta, git integration, avisos manuales).

| Tema | Épica | Foco | Paquete |
|---|---|---|---|
| **T-A · Gobernanza y Configuración** | EP-01 · Parámetros Globales | Versionado, outbox y propagación | `administration` |
| | EP-02 · Administración de la Plataforma | Borde de seguridad con T01, auditoría | `administration` |
| | EP-03 · Modelos LLM y Golden Set | Catálogo, calibración, conmutación | `administration` |
| **T-B · Analítica Institucional** | EP-04 · Contratos de Lectura e Ingesta | Consumo, deduplicación, frescura | `reporting` |
| | EP-05 · Analítica, Reportes y Panel | Read model, RLS, riesgo, alertas, export | `reporting` |

## Historias de usuario y estado

| Historia | Épica | Alcance | Estado |
|---|---|---|---|
| US-01 | EP-01 | Modificación y versionado de parámetros globales | Entregada (S1) |
| US-02 | EP-01 | Propagación del cambio: outbox + Kafka + DLT | Entregada (S1) |
| US-03 | EP-02 | Borde de seguridad e integración de identidades con T01 | Entregada (S1) |
| US-04 | EP-03 | Proveedores LLM reales (credenciales, alta, prueba) | Entregada (S2) |
| US-05 | EP-03 | Modelos y conmutación (uno activo, resto standby) | Entregada (S2) |
| US-06 | EP-03 | Golden set: ejecución delegada a T07 | Backoffice administra perfiles y corridas; la ejecución y el scoring son de T07 |
| US-07 | EP-03 | Monitor de deriva del modelo | **No implementada como tal**: vive del lado de T07; acá solo se consumen `SCORE_CALCULATED` / `SCORE_DEFERRED` |
| US-08 | EP-04 | Ingesta de los temas productores | Entregada (S1 acotada, ampliada en S2/S3 con flags por fuente) |
| US-09 | EP-05 | Exportación asíncrona (CSV/PDF) | Entregada (S2) |
| US-10 | EP-04 | Registro de contratos y frescura ≤ PAR-23 | Entregada (S1 registro, S2 frescura) |
| US-11 | EP-05 | Read models y riesgo por cohorte | Entregada (S2) |
| US-12 | EP-05 | Panel docente con RLS por curso | Entregada (S2) |
| US-13 | EP-05 | CSAT anónimo con `N ≥ 5` | Entregada (S2) |
| US-14 | EP-05 | Alertas configurables y evaluador periódico | Entregada (S2/S3) |
| US-15 | EP-05 | Reportes docentes dinámicos (plantillas + métricas) | Entregada (S2 fase 1, ampliada en S3) |

> **Corrección respecto del backlog original:** US-03 no terminó siendo "gestión de
> administradores con salvaguarda cero-admin". La administración de identidades quedó en **T01**;
> en el Backoffice US-03 se resolvió como **borde de seguridad**: filtro de headers del Gateway,
> roles/scopes y auditoría administrativa (`identity.audit.events`). No existe gestión de cuentas
> ni rol `AUDITOR` en este repo.

## Los sprints

### Sprint 1 — el circuito de la demo

- **Alcance:** US-01, US-02, US-03, US-08 acotada y el registro de contratos de EP-04.
- **Fuera de alcance por decisión:** US-04 (modelos de IA), que pasa al S2.
- **Decisiones de arquitectura:** mono-módulo, 1 datasource y 2 esquemas; el contrato de eventos
  pasa al sobre de seis campos; el outbox reemplaza la publicación directa.
- **Resultado:** parámetros versionados con historial, outbox con backoff y DLT, filtro de
  seguridad del Gateway, ingesta de T03/T02 y registro de contratos en `reporting.source_contract`.

### Sprint 2 — reporting y contratos

- **Arrastre:** cierre del S1, registro completo PAR-01..27, proveedores y modelos LLM reales,
  deuda de acceso por rol en el frontend, outbox y borde del Gateway.
- **Reporting:** read models y riesgo (HU11), panel docente con RLS (HU12), frescura (HU10-bis),
  reportes dinámicos (US-15), CSAT (HU13), alertas (HU14) y exportación asíncrona (HU09).
- **Resultado:** panel docente con RLS por curso, proyección cada 60 s, umbral de frescura PAR-23,
  export jobs con `EXPORT_READY`, CSAT con supresión de muestras chicas y evaluador de alertas.

### Sprint 3 — gobernanza avanzada y experiencia docente

Ocho **slices verticales full-stack**, uno por desarrollador activo (Ana en documentación y
Taiga). Cada slice tiene tareas `SL-xx.Tn` con criterios de aceptación y DoD propio.

| Slice | Responsable | Alcance | Migración |
|---|---|---|---|
| SL-01 | Luciano Paz | Rutas docentes, shell de navegación y permisos | — |
| SL-02 | Team Member 05 | Motor dinámico de parámetros (catálogo, creación, validación) | `V35` |
| SL-03 | Team Member 02 | Parámetros de sistema `SYS-01..08` y `core/format` | `V36`, `V41–V44`, `V53` |
| SL-04 | Team Member 01 | Auditoría de negocio con diff antes/después | — |
| SL-05 | Team Member 07 | Monitoreo de ingesta y dashboard de sistemas | — |
| SL-06 | Team Member 03 | Dashboard de cursos, fechas default y exportación | — |
| SL-07 | Team Member 06 | Alertas configurables y acción "Notificar" | `V37`, `V56` |
| SL-08 | Team Member 04 | Panel docente (vidas y riesgo), CSAT y avisos manuales; XP desde su tema dueño | `V38`, `V46`, `V51` |

La tabla cita versiones reales del repositorio, que difieren de las reservas del plan original.
Hay 63 archivos de migración hasta V170 en `develop` (`cc5c1dfb`, con huecos). La aplicación de
cada migración se verifica por entorno, no se deduce de su merge.

Desde la actualización general #261 (24/10) se integraron **22 PRs**: 76 commits y 189 archivos
cambiados hasta `303c837a`. Son medidas del cambio, no un porcentaje de cumplimiento del backlog.
El detalle funcional y los pendientes están en
[`14-avances-y-pendientes.md`](14-avances-y-pendientes.md).

## Capacidad y estimación

- Estimación por **SP (Fibonacci)** a nivel historia y **horas** a nivel tarea.
- El S3 se dimensionó por **LoC netas** (producción + tests), con un promedio de ~838 por
  desarrollador y un desvío máximo de ±7,4%.
- La capacidad se calculó con 8 desarrolladores activos; documentación y Taiga no consumen
  capacidad de desarrollo.
- Regla de revisión cruzada: **nadie testea ni revisa su propio código**.

## Prioridad (MoSCoW, criterio de cátedra)

| Nivel | Criterio |
|---|---|
| **Must** | Núcleo del dominio y lo que otros equipos necesitan; los **contratos de lectura** son la dependencia crítica |
| **Should** | Se diseña ahora y se implementa después |
| **Could** | Extra; un extra a medias vale menos que un núcleo terminado |

En la práctica, todo lo marcado Must del S1/S2 está entregado; las historias Could/Should
(US-09, US-13, US-14) también entraron y quedaron implementadas.

## DoD aplicado a cada historia

1. Tests unitarios y de integración en verde.
2. Cobertura JaCoCo ≥ 90% (gate de `verify`).
3. Checkstyle y PMD sin hallazgos.
4. Contrato documentado (endpoint, evento o tabla) y agregado a esta documentación.
5. Revisión cruzada por un integrante distinto del autor.
6. Migración Flyway con su entrada en `global_parameter_history` si siembra parámetros.

## Deuda y límites conocidos

- El detalle de deriva de modelos (US-07) no está en este repo: el Backoffice no evalúa LLMs.
- Las fuentes de ingesta T05, T07, T08, T10 y las encuestas de T02 vienen encendidas solo en el perfil
  `prod` (el default de la aplicación es apagado) y cada una se apaga con su variable. La proyección
  del padrón de T02 y la validación de pertenencia docente siguen apagadas por defecto. Ver
  `08-eventos-kafka.md` y `09-despliegue.md`.
- La verificación automática (`verify.yml`) no corre en PRs a `develop`; ver `09-despliegue.md`.
- Los riesgos técnicos abiertos y el análisis del read model están en `12-riesgo-read-model.md`.
- Duración sostenida de alertas: la #303 (H-10) se integró el 01/11 con la ventana persistente de
  infracción (`reporting.alert_breach`, V168). La issue #282 sigue abierta en GitHub al 02/11.
- Resolver de nombres en exportaciones: sigue `NoOpExportNameResolver` y un IT deshabilitado (#254).
- Integrado después del corte del 27/10: edición integral y baja lógica de parámetros (#288),
  panel docente de plataforma (#290) y permisos y organizaciones (#292). La #232 y la #243 se
  cerraron sin mergear; los estados de KPIs, NPS y participación de encuestas llegaron después por
  la #307.
- Integrado entre el 31/10 y el 02/11: aviso por organización (#301), reintentos, DLT y lock por
  réplica (#302), duración sostenida de umbrales (#303), parámetros por organización (#311),
  roadmap.events de T10 (#312), búsqueda y orden en el monitor de ingesta (#315) y en la auditoría
  (#317), prácticos de T05 en prod (#321) y métricas de encuesta del constructor (#324). La lista
  completa está en el capítulo 14.
- Cola abierta al 02/11: solo la #323 (límites del período SYS-05), sin migraciones. Si otra PR
  reserva una versión, recalcular después de cada merge.
- No usar una issue abierta como prueba única de falta de implementación: #252 ya tiene fix
  integrado; #253 ya tiene normalización por tipo en producción, aunque su IT sigue deshabilitado.
  Ver el registro de evidencias en el capítulo 14.
