# RULES — Invariantes de negocio (NUNCA violar)

Estas reglas no se negocian en código. Si un requerimiento parece contradecirlas, preguntá antes
de cambiar nada.

1. **Configuración hacia adelante:** un cambio de parámetro **nunca** recalcula XP, monedas ni
   métricas históricas (RF-CFG-06). Cada cambio crea una versión nueva.
2. **Historial obligatorio:** todo cambio de parámetro deja fila en
   `administration.global_parameter_history` y evento de auditoría en la misma transacción.
   Ningún parámetro se siembra sin su entrada de historial en la misma migración.
3. **Un solo dueño:** el Backoffice es dueño y gobernador de los parámetros globales (`PAR-*`) y de
   los settings de sistema (`SYS-*`). Los demás temas los **leen**; no los escriben por API.
4. **Solo ADMIN muta parámetros globales y settings.** `PROFESSOR` puede leer (según expresión) y
   operar reportes de su cohorte; nunca cambiar configuración global (RF-CFG-05).
5. **Un único evaluador activo:** el modelo de IA en uso es uno solo; el resto queda en standby. Un
   modelo se habilita solo si su calibración está aprobada dentro de la tolerancia vigente.
6. **El Backoffice no invoca LLMs.** Delega evaluación y calibración en T07; solo administra
   perfiles, dispara corridas y consume resultados.
7. **Auditoría inmutable:** los eventos de auditoría no se modifican ni se borran desde las APIs
   administrativas (RF-AUD-04). Se leen con filtros; no hay `PUT`/`DELETE` de auditoría.
8. **Anonimato de encuestas:** los reportes consumen agregados anónimos; ninguna operación
   reconstruye autor ↔ respuesta (RF-ENC-04/12). Con menos de 5 respuestas, el backend responde
   `INSUFFICIENT_SAMPLE` y suprime los promedios.
9. **Sin rankings de alumnos:** el panel docente muestra estado y factores, no una tabla de
   posiciones.
10. **Aislamiento por organización y curso:** toda lectura de reportes pasa por RLS con
    `app.current_organization` y `app.current_course`. El valor `ALL` solo se deriva del rol
    `ADMIN` y rige dentro de su organización; `SYSTEM` queda para procesos de plataforma.
11. **Un solo datasource, dos esquemas:** `administration` y `reporting` viven en la misma base.
    Un contexto **no** escribe en las tablas del otro salvo a través de su servicio; no hay acceso
    a bases de otros microservicios.
12. **Atomicidad del outbox:** si el evento no se puede encolar, la operación de negocio falla. No
    existe "guardo y después aviso".
13. **Idempotencia:** las mutaciones críticas son idempotentes por `Idempotency-Key`; los
    consumidores deduplican por `(event_id, consumer)`.
14. **No implementar dominios ajenos:** el Backoffice no crea usuarios, cursos, matrículas,
    desafíos, transacciones ni publicaciones de mercado. Solo consume sus eventos y expone
    gobernanza/analítica.
15. **Borrado:** no se borra historia académica. Los borrados permitidos están acotados y
    documentados: plantillas de reporte, umbrales de alerta (baja lógica con `deleted_at`), catálogo
    de LLM (lo borra T07), alertas de monitoreo (baja lógica con `deleted_at`, V56) y limpieza
    del read model durante una reproyección.
16. **Los flags de integración no se fuerzan en código.** Una fuente apagada por contrato abierto
    sigue apagada hasta que el contrato cierre.
17. **Trazabilidad:** toda petición conserva `X-Request-Id` y `traceparent`; los eventos los llevan
    como headers.
