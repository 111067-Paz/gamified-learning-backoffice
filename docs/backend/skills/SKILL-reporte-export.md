# SKILL — Reportes y exportación

> Dos caminos distintos: **reporte dinámico** (se ejecuta y devuelve datos) y **exportación
> asíncrona** (job en background + descarga). No los mezcles.

## A. Reporte dinámico (`/reports/run`)

1. El cliente manda `POST /api/backoffice/reports/run` con plantilla, período, dimensiones y
   filtros.
2. `ReportRunController` delega en el servicio; el servicio:
   - resuelve el alcance con `ReportScopeResolver.resolve(courseId)` (aplica RLS);
   - resuelve el período (mínimo de días según SYS-05; un rango inválido es `422`);
   - ejecuta la consulta de agregación sobre el read model;
   - aplica las reglas de métricas (`MetricRules`) y anonimato.
3. La respuesta es un DTO en `snake_case`; nunca una entidad.
4. Todo acceso a `reporting` pasa por el scope: no consultes tablas de reportes sin RLS.

### Reglas de presentación

- Sin UUID crudos ni IDs técnicos en columnas visibles.
- Sin rankings de alumnos.
- CSAT con menos de 5 respuestas: `INSUFFICIENT_SAMPLE`, promedios suprimidos en backend.
- El estado de frescura se muestra con su `health_status`; no inventes "en tiempo real".

## B. Exportación asíncrona (`/reports/exports`)

### 1. Crear el job

```http
POST /api/backoffice/reports/exports
```

```json
{
  "export_type": "TEACHER_PANEL",
  "format": "CSV",
  "course_id": "COH-2026-2W2",
  "filters": { }
}
```

- `export_type`: `COHORT_SUMMARY`, `TEACHER_PANEL`, `DYNAMIC_METRICS`, `PARAMETERS_AUDIT`,
  `AI_CONSUMPTION_METRICS`, `STUDENTS_AT_RISK`.
- `format`: `CSV` (default), `PDF`, `XLSX`.
- `course_id` es obligatorio salvo en los tipos de plataforma.
- El job nace `PENDING` con `requester_id` y `requester_role` del contexto.

### 2. Procesamiento

- `AsyncReportExportProcessor` toma el job: `PENDING → PROCESSING → COMPLETED | FAILED`.
- Genera el archivo con los writers de `ExportFileWriters` (CSV/PDF/XLSX).
- Guarda `file_content`, `file_name`, `download_url` y `expires_at` (24 h).
- Al terminar, publica `EXPORT_READY` por el **outbox** hacia `notifications.events`, con
  `partition_key = course_id` (o `export_id` si no hay curso).
- Un fallo guarda `error_message` y deja el job `FAILED`; no reintentes a mano sin cambiar el
  estado.

### 3. Consultar y descargar

- `GET /reports/exports/{id}` → estado del job.
- `GET /reports/exports/{id}/download` → archivo, solo si está `COMPLETED` y no venció.
- El nombre del archivo se sanitiza para el header (`ExportFileNames.safeForHeader`).
- Un job `EXPIRED` no se descarga: hay que pedir uno nuevo.

### 4. Export sincrónico de KPIs

`GET /reports/courses/{courseId}/kpis/export?format=CSV|PDF|XLSX` devuelve el archivo en la misma
respuesta. Es para KPIs acotados, no para el dataset completo.

## C. Agregar un tipo de exportación

1. Agregá el valor al enum `ExportType`.
2. Implementá el generador en el processor (o en un writer dedicado).
3. Definí qué consulta/read model usa y **pasala por el scope** (RLS).
4. Definí el nombre del archivo (sin IDs crudos) y las columnas.
5. Actualizá `docs/backend/docs/05-endpoints.md` y la tabla de `04-modelo-datos.md` si cambia el
   esquema.
6. Tests: job completo (CSV y PDF), job fallido, descarga vencida y descarga de otro usuario/curso.

## Checklist de privacidad

- [ ] El `course_id` del request pasa por `ReportScopeResolver`.
- [ ] Un `PROFESSOR` no puede exportar un curso ajeno (403).
- [ ] Un `STUDENT` no accede a ningún endpoint de reportes.
- [ ] Sin PII innecesaria ni IDs técnicos en el archivo.
- [ ] CSAT suprimido si `N < 5`.
- [ ] `EXPORT_READY` no lleva datos de alumnos, solo metadatos del archivo.

## Comportamiento vigente y pendientes (27/10/2026)

- El período se toma de SYS-05 en cada request; no fijar 7/30/180 como límites invariables.
  Son el respaldo de settings; `reporting.dynamic.*` se usa si el servicio no existe o falla.
- `PARAMETERS_AUDIT` persiste los filtros del pedido en `export_job.filters` (V48).
- El resolver conectado sigue siendo `NoOpExportNameResolver`: usa etiquetas neutras como
  «Alumno N» y «Curso sin nombre». El adaptador real de nombres está pendiente (#254) y su IT
  sigue deshabilitado; no confundirlo con cobertura ejecutada.
- El panel por curso agrega `current_lives` desde V51; no asumir que ese enriquecimiento se
  ejecuta para cualquier exportación.
- El resumen global agregado `/reports/platform/overview` está integrado (#260), solo ADMIN.
  El panel docente global de #290 y los estados nuevos de KPIs de #243 aún no están en `develop`.
