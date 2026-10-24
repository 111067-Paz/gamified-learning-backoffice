# Tarea 2 — Registro de parámetros PAR-01..23 (propuesta histórica)

> **Estado:** propuesta del backlog inicial, **no** es el diseño vigente. Se conserva como registro
> de lo planificado.
>
> **Qué cambió:** el catálogo real llegó a **PAR-01..20, 22, 23, 24, 26 y 27** (PAR-21 suspendido,
> PAR-25 reservado), más los settings `SYS-01..07`. Además existe un **motor dinámico**: las
> definiciones viven en `parameter_definition` y la validación es por estrategia, no por `switch`.
> Los overrides por cohorte los persiste **T02**, no el Backoffice.

**Dónde está lo implementado:**

- `../docs/04-modelo-datos.md` — tablas, seeds y valores.
- `../docs/05-endpoints.md` — parámetros, definiciones, `course-defaults` y `validate`.
- `../skills/SKILL-parametro-dinamico.md`.
- `../rules/RULES-invariantes.md`.
