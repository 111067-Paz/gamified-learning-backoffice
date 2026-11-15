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
  `AI_CONSUMPTION_METRICS`, `STUDENTS_AT_RISK`, `ORGANIZATION_SUMMARY`.
- `format`: `CSV` (default), `PDF`, `XLSX` (`ORGANIZATION_SUMMARY` solo PDF).
- `course_id` es obligatorio salvo en los tipos de plataforma / `ORGANIZATION_SUMMARY`.
- El job nace `PENDING` con `requester_id` y `requester_role` del contexto.
- `language` (`es` por defecto, `en`, `pt`) elige el idioma de los textos que rodean la tabla en PDF y Excel
  (`ReportTexts`, `reports/export_texts*.properties`). El job lo guarda en `export_job.language`. En
  `ORGANIZATION_SUMMARY` también traduce encabezados, celdas y formatos de fecha (`MM/dd/yyyy` en `en`,
  `dd/MM/yyyy` en `es`/`pt`); en los demás tipos la tabla sigue en español (comparten CSV).
- Si el reporte no tiene filas, el pedido se rechaza con **422 `BACKOFFICE_EXPORT_NO_DATA`** antes de crear el
  job (`ExportDataPrecheck`), en cualquier formato. El front lo muestra como aviso; no se genera ni se descarga
  ningún archivo vacío.
- El PDF lleva, además de la tabla, el logo de la organización (setting `SYS-07` —PNG/SVG/WebP normalizado a
  PNG— o, si falta o no es legible como PNG, fallback global al logo en `users-service` T01), el título y
  una descripción del tipo de reporte, la fecha de generación, los KPIs resumen y un pie con «Pág. N de M»
  (`ExportReportMetaFactory`). `ORGANIZATION_SUMMARY` agrega además subtítulo institucional, grillas 2x4 de
  KPIs y marca de agua diagonal con el nombre de la organización (`watermark = true`). Aplica a las
  exportaciones asíncronas; el export de KPI de CSAT (`CsatKpiExportServiceImpl`) sigue armando una tabla
  sin esta información.

**`DYNAMIC_METRICS`** exporta un reporte dinámico: el pedido lleva su definición, con los mismos nombres
y reglas que `POST /reports/run`, y **exactamente una** de estas dos fuentes (`DynamicExportDefinitionCodec`):

```json
{
  "export_type": "DYNAMIC_METRICS",
  "format": "XLSX",
  "config": {
    "course_id": "COH-2026-2W2",
    "metrics": ["APPROVAL_RATE", "ACTIVE_STUDENTS"],
    "group_by": ["WEEK", "RISK_LEVEL"],
    "from": "2026-10-01",
    "to": "2026-10-28"
  }
}
```

- Con `template_id` en lugar de `config` se exporta una plantilla del propio usuario (404 si es ajena o no
  existe). `config` y `template_id` en otro tipo de export son un 400.
- El curso sale de la definición (sin curso: plataforma, solo ADMIN) y pasa por `ReportScopeResolver`.
- La definición se valida **al pedir el export** (mismas reglas y mismo límite de período, SYS-05, que
  `/reports/run`): si algo falla responde 400, 403, 404 o 422 y no se crea el job. El período queda
  resuelto en `export_job.report_definition`.

### 2. Procesamiento

- `AsyncReportExportProcessor` toma el job: `PENDING → PROCESSING → COMPLETED | FAILED`.
- Genera el archivo con los writers de `ExportFileWriters` (CSV/PDF/XLSX).
- Guarda `file_content`, `file_name`, `download_url` y `expires_at` (24 h).
- Al terminar, publica `EXPORT_READY` por el **outbox** hacia `notifications.events`, con
  `partition_key = requester_id`: la clave es el destinatario (issue #182).
- Un fallo guarda `error_message` y deja el job `FAILED`; no reintentes a mano sin cambiar el
  estado. El mensaje es genérico (`Export failed`), salvo el de un error de negocio del motor (por
  ejemplo un reporte con demasiados intentos), que dice qué acotar y no lleva datos.
- `DYNAMIC_METRICS` lee `report_definition` y ejecuta el motor (`DynamicReportRows`) dentro de la misma
  transacción de solo lectura y con el mismo alcance (RLS) que los demás tipos. Sus columnas dependen de
  la definición (dimensiones, métricas calculables hoy y período), por eso no tiene encabezados por tipo.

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
3. Definí qué consulta/read model usa y **pasala por el scope** (RLS). El job lee con el rol
   `backoffice_rls`, que solo tiene `SELECT` sobre `reporting`: no leas `administration` ni los
   settings (SYS-05) desde dentro del job, porque PostgreSQL aborta la transacción con
   `permission denied`. Resolvelo al pedir el export y guardalo en el job (como el período de
   `DYNAMIC_METRICS`).
4. Definí el nombre del archivo (sin IDs crudos) y las columnas. Si las columnas dependen de lo que pide el
   usuario (como en `DYNAMIC_METRICS`), devolvé una `ExportTable` completa desde el formatter en lugar de
   encabezados fijos por tipo.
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

## Comportamiento vigente y pendientes (02/11/2026)

- El período se toma de SYS-05 en cada request; no fijar 7/30/180 como límites invariables.
  Son el respaldo de settings; `reporting.dynamic.*` se usa si el servicio no existe o falla.
- `PARAMETERS_AUDIT` persiste los filtros del pedido en `export_job.filters` (V48).
- El resolver conectado sigue siendo `NoOpExportNameResolver`: usa etiquetas neutras como
  «Alumno N» y «Curso sin nombre». El adaptador real de nombres está pendiente (#254) y su IT
  sigue deshabilitado; no confundirlo con cobertura ejecutada.
- El panel por curso agrega `current_lives` desde V51; no asumir que ese enriquecimiento se
  ejecuta para cualquier exportación.
- El resumen global agregado `/reports/platform/overview` está integrado (#260), solo ADMIN.
  El panel docente de toda la organización (`/reports/platform/teacher`, #290) también está
  integrado y exige `backoffice.org-reports.read`. La #243 se cerró sin mergear, pero
  `CsatKpiDto` ya trae `status`, `nps` y `participation` desde la #307 (V162).
- Toda lectura y exportación de reporting queda acotada a la organización activa y al curso por
  RLS (`app.current_organization`, `app.current_course`); `export_job.organization_id` es
  obligatorio (V150).
- Un export `DYNAMIC_METRICS` guarda su definición, con el período ya resuelto, en
  `export_job.report_definition` (V156, #297) y usa los datos reales de la corrida.
- El export `PARAMETERS_AUDIT` lee `organization_parameter_history`; el rol de base necesita el
  `SELECT` de V153 o el job termina `FAILED`.
- El monitor de ingesta por período (`/reports/ingestion/*`, #294, V155) no usa exportaciones.
