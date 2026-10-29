# Tarea 1 — Administración de plataforma (propuesta histórica)

> **Estado:** propuesta del backlog inicial, **no** es el diseño vigente. Se conserva como registro
> de lo planificado.
>
> **Qué cambió:** esta tarea proponía que el Backoffice gestionara cuentas, roles y la salvaguarda
> del último ADMIN. Esa responsabilidad quedó en **T01 (Identidad)**. En el Backoffice, EP-02 se
> resolvió como **borde de seguridad**: filtro de headers del Gateway, roles/scopes, auditoría
> administrativa y la integración global de GitHub.

**Dónde está lo implementado:**

- `../docs/07-seguridad.md` — identidad, roles, scopes, RLS y secretos.
- `../docs/05-endpoints.md` — endpoints de auditoría y git integration.
- `../docs/11-epicas-historias.md` — EP-02.
- `../rules/RULES-seguridad.md`.
