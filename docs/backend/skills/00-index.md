# Skills (Backend) — Índice

> Las **Skills** son procedimientos concretos: "cómo se hace X". Son recetas paso a paso; cada una
> asume que ya leíste el `docs/` correspondiente y que respetás las `rules/`.

## Base

| Skill | Para qué |
|---|---|
| `SKILL-build-test.md` | Compilar, correr tests y `verify`, levantar infra local y ejecutar la app |
| `SKILL-endpoint.md` | Agregar un endpoint REST completo (controller → servicio → persistencia) |
| `SKILL-caso-uso.md` | Estructurar un caso de uso y elegir el patrón correcto |
| `SKILL-error-problemdetail.md` | Agregar códigos y respuestas con RFC 9457 (`ProblemDetail`) |

## Datos y mensajería

| Skill | Para qué |
|---|---|
| `SKILL-migracion-flyway.md` | Crear una migración aditiva, seeds, RLS y sus tests |
| `SKILL-evento.md` | Publicar por outbox y consumir con idempotencia y DLT |
| `SKILL-consumo-kafka-ingesta.md` | Sumar una fuente nueva de ingesta detrás de un flag |
| `SKILL-parametro-dinamico.md` | Crear/validar parámetros con el motor de definiciones |

## Analítica y gobierno

| Skill | Para qué |
|---|---|
| `SKILL-reporte-export.md` | Reportes dinámicos, exportación asíncrona y descarga |
| `SKILL-auditoria.md` | Publicar auditoría administrativa y consultarla |
| `SKILL-despliegue.md` | Compose, perfiles, Flyway por ambiente y despliegue en la plataforma |

> Regla transversal: después de cada tarea, verificá que `docs/backend/` siga reflejando el código
> (actualizá `docs/`, `rules/` o `skills/` si cambió algo).
