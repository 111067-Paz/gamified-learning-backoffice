# Tarea 3 — Gestión del proveedor LLM (propuesta histórica)

> **Estado:** propuesta del backlog inicial, **no** es el diseño vigente. Se conserva como registro
> de lo planificado.
>
> **Qué cambió:** el catálogo de proveedores y modelos, la conmutación y las corridas de calibración
> se implementaron como **fachada ADMIN sobre T07**. La ejecución del golden set, el veredicto y el
> scoring son de T07; el Backoffice no invoca LLMs ni detecta deriva por su cuenta. El evento
> `ModelProviderChanged` no se publica desde acá.

**Dónde está lo implementado:**

- `../docs/11-epicas-historias.md` — EP-03 y estado real de US-04..US-07.
- `../docs/13-calibracion-par14-veredicto.md` — algoritmo, PAR-14 y brechas con T07.
- `../docs/05-endpoints.md` — fachadas `/api/backoffice/llm/**`.
