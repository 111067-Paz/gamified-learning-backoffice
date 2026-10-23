# Tarea 4 — Contratos de lectura con los seis temas (propuesta histórica)

> **Estado:** propuesta del backlog inicial, **no** es el diseño vigente. Se conserva como registro
> de lo planificado.
>
> **Qué cambió:** los contratos se cerraron por topic y quedaron registrados en
> `reporting.source_contract`. La ingesta consume `challenges.events`, `courses.events`,
> `accounting.events`, `roadmap.events`, `llm.events` y `sandbox.events`, con flags por fuente y
> deduplicación en `processed_event`. El padrón de T02 y varios eventos siguen detrás de flags
> hasta que cierren sus contratos.

**Dónde está lo implementado:**

- `../docs/08-eventos-kafka.md` — topics, grupos, envelope, outbox y DLT.
- `../docs/04-modelo-datos.md` — `source_contract`, `ingested_event`, `ingestion_counter`.
- `../skills/SKILL-consumo-kafka-ingesta.md`.
- `../rules/RULES-eventos.md`.
