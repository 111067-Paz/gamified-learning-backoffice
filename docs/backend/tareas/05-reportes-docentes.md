# Tarea 5 — Reportes docentes (propuesta histórica)

> **Estado:** propuesta del backlog inicial, **no** es el diseño vigente. Se conserva como registro
> de lo planificado.
>
> **Qué cambió:** los reportes docentes se implementaron sobre el read model con **RLS por curso**,
> plantillas dinámicas, ejecución de métricas, CSAT anónimo, alertas y exportación asíncrona
> (CSV/PDF/XLSX). La pertenencia docente contra T02 y el PAR-12 por cohorte están detrás de flags.

**Dónde está lo implementado:**

- `../docs/11-epicas-historias.md` — EP-05.
- `../docs/05-endpoints.md` — `/reports/**` y `/reports/exports/**`.
- `../docs/12-riesgo-read-model.md` — riesgo y read model.
- `../skills/SKILL-reporte-export.md`.
