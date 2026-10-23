# Rules (Backend) — Índice

> Las **Rules** son restricciones imperativas: "hacé" / "no hagas". **Tienen prioridad** sobre
> cualquier preferencia de estilo del agente. Si un `docs/` contradice una rule, manda la rule y
> reportá la contradicción.

| Archivo | Contenido | Cuándo aplica |
|---|---|---|
| `RULES-stack.md` | Stack, estructura de paquetes, capas, convenciones de código y tests | **Siempre que escribas código** |
| `RULES-invariantes.md` | Reglas de negocio que NUNCA se violan | **Siempre** |
| `RULES-eventos.md` | Envelope, topics, grupos, Outbox, idempotencia, DLT | Cuando publiques o consumas eventos |
| `RULES-seguridad.md` | Headers del Gateway, roles, scopes, RLS, secretos | **Siempre que toques seguridad o endpoints** |
| `RULES-errores.md` | Contrato RFC 9457, códigos, validaciones, 401/403 | Cuando agregues o cambies respuestas de error |

> Orden sugerido de lectura para un agente que arranca:
> `RULES-invariantes.md` → `RULES-stack.md` → el resto según la tarea.
>
> Recordá: `docs/` describe **cómo está implementado**; `rules/` manda sobre lo que podés escribir;
> `skills/` explica **cómo hacer** cada procedimiento.
