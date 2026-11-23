# Backend — Índice de redirección

> **LEELO PRIMERO.** Este mapa te dice qué archivo leer según la tarea. No leas todo: buscá tu tarea
> y entrá al/los archivo(s) indicado(s).

## Corte de la documentación

Los capítulos 01 a 12 están contrastados con `develop` al **02/11/2026**, commit `cc5c1dfb`. El
17/11/2026 (commit `c0b96ed3`) se contrastaron de nuevo, con el código como fuente de la verdad, las
rutas y roles de `05-endpoints.md`, los defaults de variables de `09-despliegue.md` y
`DEVELOPMENT.md`, las migraciones de `04-modelo-datos.md` y las rutas anónimas; lo demás conserva el
corte del 02/11. El
merge no acredita que una funcionalidad esté desplegada ni que sus flags estén activos. El
registro de avances, brechas y PR pendientes, con el corte histórico del 27/10 (`303c837a`), está
en [`docs/14-avances-y-pendientes.md`](docs/14-avances-y-pendientes.md).

## Contexto rápido

- **Stack:** Java 21 · Spring Boot 4.0.0 · Maven **mono-módulo** · PostgreSQL 16 (1 datasource,
  2 esquemas) · Kafka · cliente de Eureka · springdoc.
- **Alcance (Tema 12 — Backoffice):** gobernanza de parámetros y settings · catálogo y calibración
  de LLM como fachada sobre T07 · auditoría administrativa · ingesta de eventos de otros temas ·
  read model y riesgo · panel docente con RLS · CSAT anónimo · alertas · exportación · frescura.
- **Arquitectura:** **1 microservicio** (`backoffice-service`) con dos contextos
  (`administration` y `reporting`) sobre una sola base. **No** hay database-per-service ni Config
  Server.
- **Consume:** identidad y roles del **T01** (Gateway) · cohorte/pertenencia de **T02** ·
  eventos de T02/T03/T05/T07/T08/T10 · topics de **T11**.
- **Prefijos:** `/api/backoffice` (canónico), `/api/backoffice/public` (anónimo), alias legacy
  `/api/administration/parameters/**` y `/api/reports/**`.
- **Organizaciones:** la organización activa llega en `X-Organization-Id`; los datos se aíslan por
  organización y curso, y los endpoints llevan `@RequirePermission` con `backoffice.*` (decide con
  `authz.mode=on`; por defecto `off`).
- **Regla clave:** el Gateway autentica; el Backoffice autoriza. No se llama a otros micros
  salteando el Gateway salvo las integraciones documentadas (T02/T07 vía cliente de servicio).

## Redirección por tarea

| Tarea | Leer |
|---|---|
| Contexto general y alcance | `docs/01-overview.md` |
| Arquitectura, despliegue lógico y multitenancy | `docs/02-arquitectura.md` |
| Microservicio, contextos y fronteras | `docs/03-microservicios.md` |
| Crear/alterar entidades, tablas, seeds o RLS | `docs/04-modelo-datos.md` + `skills/SKILL-migracion-flyway.md` |
| Agregar o modificar un endpoint | `docs/05-endpoints.md` + `skills/SKILL-endpoint.md` + `rules/RULES-stack.md` |
| Cambiar el contrato de error | `rules/RULES-errores.md` + `skills/SKILL-error-problemdetail.md` |
| Aplicar un patrón de diseño | `docs/06-patrones.md` + `skills/SKILL-caso-uso.md` |
| Seguridad, roles, scopes, RLS, secretos | `docs/07-seguridad.md` + `rules/RULES-seguridad.md` |
| Publicar o consumir eventos | `docs/08-eventos-kafka.md` + `skills/SKILL-evento.md` + `skills/SKILL-consumo-kafka-ingesta.md` + `rules/RULES-eventos.md` |
| Parámetros dinámicos y settings | `docs/04-modelo-datos.md` + `skills/SKILL-parametro-dinamico.md` |
| Reportes, métricas y exportación | `docs/05-endpoints.md` + `skills/SKILL-reporte-export.md` |
| Auditoría administrativa | `docs/07-seguridad.md` + `skills/SKILL-auditoria.md` |
| Despliegue, compose, perfiles y CI | `docs/09-despliegue.md` + `skills/SKILL-despliegue.md` |
| Planificación, sprints y estado del backlog | `docs/10-planificacion.md` |
| Épicas e historias: diseño por épica | `docs/11-epicas-historias.md` |
| Riesgo por cohorte y read model (HU11) | `docs/12-riesgo-read-model.md` |
| Calibración del evaluador, PAR-14 y veredicto (HU07) | `docs/13-calibracion-par14-veredicto.md` |
| Avances desde la última actualización y pendientes de implementación | `docs/14-avances-y-pendientes.md` |
| Compilar, testear, ejecutar | `skills/SKILL-build-test.md` |
| Reglas que NUNCA se deben violar | `rules/RULES-invariantes.md` (leer siempre) |

## Proyección de auditoría de cursos

`CourseEventConsumer` proyecta cinco eventos de `courses.events` hacia `audit_entry`, antes del
switch de conteos de archivado y con `audit.course-events.enabled=true` por defecto. Tipos,
deduplicación (`courses-audit-consumer` y clave única de origen), reintentos y DLT en
[08 — Eventos con Kafka](docs/08-eventos-kafka.md#proyección-de-auditoría-de-cursos).
Los límites del historial y la consulta previa al despliegue están en el
[plan de auditoría, Fase 3](../Task/plan-auditoria-admin.md#fase-3--cursos-camino-b-lo-que-ya-llega-por-coursesevents-m).

## Proyección de auditoría de credenciales LLM

`LlmEventConsumer` proyecta los seis eventos `PROVIDER_CREDENTIAL_*` de T07 (`llm.events`, contrato
`tpi-llm#511` / `#536`) hacia `audit_entry` con `audit.llm-credential-events.enabled=true` por
defecto. Estos eventos no se almacenan en `ingested_event`: apagar el flag los descarta sin
recuperación local. Ver [08 — Eventos con Kafka](docs/08-eventos-kafka.md#proyección-de-auditoría-de-credenciales-llm).

## Planes vivos (fuera de `docs/backend/`)

| Documento | Qué contiene |
|---|---|
| `docs/Task/tareas-sprint1.md` y `docs/Task/dev-N.md` | Plan y tareas del Sprint 1 |
| `docs/sprint02/` | Plan del Sprint 2 y auditorías |
| `docs/sprint03/` | Plan canónico del Sprint 3 (8 slices), contratos y guías |
| `docs/Contracts/` | Contratos con otros temas y contratos externos |

`docs/backend/tareas/01..05` son **propuestas históricas** del backlog inicial: no describen el
diseño vigente. Cada archivo indica dónde está lo implementado.

## Orden recomendado para un agente que arranca

1. `docs/01-overview.md` (contexto).
2. `rules/RULES-invariantes.md` (no romper nada).
3. `rules/RULES-stack.md` (convenciones de código).
4. Recién ahí, el `docs/` + `skills/` específico de tu tarea.

## Convenciones de archivo

- Los `docs/*` describen **qué** y **por qué**. Los `rules/*` dicen **qué está prohibido/obligado**.
  Los `skills/*` dicen **cómo** se hace.
- Los `rules/*` tienen prioridad sobre cualquier preferencia de estilo del agente. Si un `docs/` y
  un `rules/` se contradicen, manda el `rules/` y hay que reportar la contradicción.
- **El Backoffice NO implementa cursos, desafíos ni usuarios**: no crees servicios ni entidades
  para esos dominios.
- Mantené este índice actualizado si agregás, renombrás o quitás archivos.
