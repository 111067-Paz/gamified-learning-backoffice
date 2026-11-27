# Informe Detallado de Contribuciones — Luciano Paz

> **Autor:** Luciano Paz (`111067-Paz`)  
> **Rol desempeñado:** Desarrollador Full-Stack (Java 21 / Spring Boot 4 + Angular 22), Referente Técnico de facto, Release Manager y Principal Revisor de Código  
> **Contexto:** Proyecto Integrador de plataforma distribuida de aprendizaje gamificado (12 equipos de microservicios; equipo de 9 personas a cargo del microservicio **Backoffice**).  
> **Período:** 19/09/2026 → 23/11/2026 · **Releases alcanzadas:** `v1.0.0` → `v3.2.0`

---

## 1. Resumen Ejecutivo

En este repositorio público se presenta el **microservicio Backend (`Backoffice`)** con su historial completo preservado y los demás integrantes anonimizados (`Team Member 01..N`) por privacidad. Adicionalmente, durante el proyecto trabajé en paralelo sobre el **monorepo Frontend Angular 22** compartido por los 12 equipos (132 contribuidores), desarrollando el módulo administrativo completo.

Mi labor abarcó cinco frentes en simultáneo:
1. **Arquitectura y cimientos:** Bootstrap del microservicio, contratos compartidos entre módulos, integración con API Gateway y observabilidad, y liderazgo de decisiones arquitectónicas clave (como evitar la duplicación del dominio LLM actuando como fachada M2M sobre el servicio LLM y rediseñar la auditoría sobre una tabla única *append-only*).
2. **Desarrollo Full-Stack End-to-End:** Implementación completa desde migraciones SQL en PostgreSQL, servicios/eventos Kafka y seguridad RLS hasta pantallas accesibles WCAG AA en Angular 22 con suites de testing unitario y de integración.
3. **Integración inter-equipos:** Diseño y cierre de contratos HTTP/Kafka con los microservicios de Usuarios/Gateway, Cursos, Desafíos, Motor LLM, Banco, Roadmap y Notificaciones, incluyendo la migración del contrato de eventos a `snake_case` y el catálogo dinámico de parámetros declarados por microservicios.
4. **Auditoría, calidad y estabilización:** Conducción de una auditoría funcional exhaustiva del backend en **5 fases** (82 hallazgos, **17 defectos críticos resueltos** en multi-tenancy, RLS, SQL y Kafka), mantenimiento del gate de Checkstyle/PMD/JaCoCo ≥ 90 % y revisión de más de **370 Pull Requests** de compañeros.
5. **Gestión de releases:** Preparación, estabilización y publicación de **4 de las 6 releases** del microservicio (`v2.0.0`, `v2.1.0`, `v3.0.0`, `v3.1.0`), más el último feature y aprobación de la release final (`v3.2.0`).

---

## 2. Métricas Verificables de Contribución

### 2.1. En este repositorio (Backend — verificable con `git log` y `git blame -M -C`)

| Indicador | Mi Contribución | Total del Repositorio | Participación |
| :--- | :---: | :---: | :---: |
| **Commits propios en este espejo (`--no-merges` en `main`)** | **345** *(424 en el repo original con docs internos)* | 1.092 *(1.271 original)* | **31,6 %** *(33,4 % original)* — **#1** |
| **Pull Requests mergeadas (proyecto original)** | **106** (99 dev + 7 releases/back-merges) | 359 | **29,5 %** — **#1** |
| **Líneas vivas actuales (`git blame -M -C` en `src/`)** | **60.667** (20.771 prod + 39.896 tests) | 219.085 | **27,7 %** — **#1** |
| **Ratio Tests / Producción (código vivo)** | **1,92x** | 1,89x | Cobertura ≥ 90 % |
| **Migraciones Flyway creadas (vigentes)** | **21** | 74 | **28,4 %** |
| **Pull Requests de compañeros revisadas (BE)** | **183** | — | Principal revisor |

> Podés verificar directamente los commits de este repositorio ejecutando:
> ```bash
> git shortlog -sn --no-merges main
> git log --author="Luciano Paz" --no-merges --stat
> ```

### 2.2. Contribución complementaria en el Frontend (Monorepo Angular 22 — 12 equipos / 132 devs)

> 👉 **Módulo Frontend Backoffice publicado en:** [`111067-Paz/gamified-learning-backoffice-fe`](https://github.com/111067-Paz/gamified-learning-backoffice-fe)

- **#1 contribuidor del monorepo completo** entre 132 desarrolladores (458 commits no-merge, **89 Pull Requests mergeadas**, **189 PRs de compañeros revisadas**).
- **47.667 líneas vivas** solo en el módulo administrativo (`features/admin/`: 20.177 producción + 27.490 specs unitarios, **20,5 %** del módulo), más aportes en dashboards compartidos, layout, i18n y preferencias globales de la plataforma.
- **Total combinado del proyecto (BE + FE):** **195 PRs mergeadas**, **882 commits no-merge**, **372 PRs de compañeros revisadas** y **108.334 líneas vivas** (40.948 producción + 67.386 tests).

---

## 3. Evolución Cronológica por Etapas

```mermaid
flowchart LR
    E1["Etapa 1 · MVP<br/>19/09 – 01/10<br/>v1.0.0"] --> E2["Etapa 2 · Reporting & LLM<br/>02/10 – 14/10<br/>v2.0.0"]
    E2 --> E3["Etapa 3 · Dinámicos & Branding<br/>15/10 – 29/10<br/>v2.1.0"]
    E3 --> E4["Etapa 4 · Multi-Org & Auditoría 5F<br/>30/10 – 05/11<br/>v3.0.0"]
    E4 --> E5["Etapa 5 · Auditoría Única & Cierre<br/>06/11 – 23/11<br/>v3.1.0 → v3.2.0"]
```

1. **Etapa 1 — Fundación y MVP (`v1.0.0`, 19/09 – 01/10):** Bootstrap del proyecto Spring Boot 4 / Java 21, Docker Compose, Transactional Outbox hacia Kafka (`V1`, `V17`), integración con API Gateway, observabilidad OpenTelemetry/Prometheus, contratos compartidos, pivote arquitectónico a fachada LLM (retiro de tablas locales duplicadas) y scopes M2M (`backoffice.parameters.read`).
2. **Etapa 2 — Reporting, Pertenencia Docente y `snake_case` (`v2.0.0`, 02/10 – 14/10):** Contratos compartidos del Sprint 2, orden estricto del Outbox por clave de partición, suite de integración con PostgreSQL RLS real, suites WireMock del cliente LLM, adaptador HTTP de pertenencia docente hacia Cursos, migración completa de Kafka y Outbox a `snake_case`, evolución de parámetros complejos (`PAR-01/02/09/12/14`) y gestión de la release `v2.0.0`.
3. **Etapa 3 — Motor Dinámico, GitHub App y Multi-Tenant Settings (`v2.1.0`, 15/10 – 29/10):** Endpoints del contrato híbrido con Cursos (`course-defaults`, `validate`, evento `PARAMETER_DEFINITION_CREATED`), **integración global con GitHub App** (`V39`), parámetros de sistema multi-tenant (`SYS-06` dominios institucionales, `SYS-07` logo, `SYS-08` favicon, `PAR-27` dispositivos de confianza), **Catálogo Dinámico de Parámetros Declarados por Microservicios** (`V47`, `V52`), ingesta de encuestas NPS y release `v2.1.0`.
4. **Etapa 4 — Multi-Organización, Permisos y Auditoría Funcional (`v3.0.0`, 30/10 – 05/11):** Atestiguamiento automático de organización desde el Gateway (`OrganizationAttestationInterceptor`), acotamiento por organización en ingesta/freshness, **Auditoría Funcional Exhaustiva del Backend en 5 fases** corrigiendo 17 defectos críticos (fugas multi-tenant, fallos con RLS, trampas SQL `NULL = NULL`, idempotencia previa a DLT e interrupción limpia de Outbox) y release `v3.0.0`.
5. **Etapa 5 — Auditoría Unificada, Informes Ejecutivos y Cierre (`v3.1.0` → `v3.2.0`, 06/11 – 23/11):** Paginación unificada en 5 endpoints de listado, ordenamiento en servidor para alertas y auditoría, optimización batch multi-tenant en `ReadModelProjector`, alcance de `GESTOR` por cursos administrados, **Informe Ejecutivo PDF de Organización** (`ORGANIZATION_SUMMARY` con logo, marca de agua diagonal y localización), **Auditoría Unificada de Organización** (`administration.audit_entry` — Fases 1, 2 y 3 + proyección de eventos de credenciales de IA del servicio LLM), resolución de bugs de exportación de plataforma y release `v3.1.0` + cierre `v3.2.0`.

---

## 4. Pilares Técnicos Construidos en este Repositorio

### 1. Infraestructura, Seguridad y Observabilidad
- Scaffolding inicial, Maven, Docker Compose (PostgreSQL 16 + Kafka KRaft + Dockerfile Distroless).
- Integración con API Gateway, trazabilidad W3C (`traceId`, `spanId`, `requestId`), Micrometer/Prometheus y logs de acceso con duración en `prod`.
- Scopes M2M (`backoffice.parameters.read`), tokens de servicio en `snake_case` y atestiguamiento de organización (`OrganizationAttestationInterceptor`).

### 2. Transactional Outbox y Mensajería Kafka
- Implementación end-to-end del patrón **Transactional Outbox** (`V1`, `V17`) con clave de partición por parámetro, reintentos, resiliencia y Dead Letter.
- Garantía de **orden estricto por clave de partición** en `findReadyToPublish` (`NOT EXISTS` de `PENDING` más antiguo con misma clave; `DEAD_LETTER` no bloquea).
- Migración completa de envelopes y payloads Kafka/Outbox a `snake_case`.

### 3. Motor de Parámetros Globales y Dinámicos
- Reglas de negocio de parámetros estructurados (`PAR-01/02/09` con curvas de niveles y XP ordenado, `PAR-12` entero, `PAR-14`, `PAR-27`).
- Contrato híbrido con el servicio de Cursos: emisión de `PARAMETER_DEFINITION_CREATED` y endpoints `course-defaults` y `validate` (con aserción de organización en llamadas M2M).
- Receptor y catálogo dinámico de parámetros declarados por microservicios (`V47`, `V52`).

### 4. Configuración Institucional Multi-Tenant e Integración GitHub App
- Integración global de **GitHub App** (`V39`) para repositorios plantilla de trabajos prácticos.
- Configuración de sistema y branding por organización: `SYS-06` (arreglo JSON de dominios institucionales), `SYS-07` (logotipo) y `SYS-08` (favicon).

### 5. Auditoría Unificada de la Organización (`administration.audit_entry`)
- Diseño e implementación en **3 fases + extensión IA** (`V178`, `V179`, `V180`):
  - **Fase 1:** Tabla única *append-only* con triggers de inmutabilidad en PostgreSQL, sanitización de secretos (`AuditSnapshotSanitizer`), `AuditRecorder`, resolución de nombres de actor post-autorización (`AuditActorNameAspect`), backfill de historial de parámetros y búsqueda/orden/exportación (`CSV`/`PDF`/`XLSX`).
  - **Fase 2:** Auditoría transaccional de acciones administrativas propias (modelos y credenciales IA, umbrales y resolución de alertas, exportaciones, integración Git).
  - **Fase 3 + IA:** Proyección de eventos de gobierno de cursos (`courses.events`) y de credenciales de IA desde el servicio LLM.

### 6. Reporting, PostgreSQL RLS, Encuestas e Informes Ejecutivos PDF
- Adaptador HTTP de pertenencia docente hacia Cursos y suite de integración de control de acceso con **PostgreSQL RLS real** (docente propio 200, ajeno 403, anti-comparación, admin global).
- Ingesta de `SURVEY_SUMMARY_CLOSED` con métricas CSAT, NPS y participación (`V162`).
- Informe ejecutivo de organización (`ORGANIZATION_SUMMARY`, `V176`) desde sesión de organización y desde plataforma, con renderizado PDF localizado, logo institucional, marca de agua diagonal y lectura paginada del catálogo de cohortes.
- Paginación unificada de 5 endpoints de listas, ordenamiento en servidor y optimización batch multi-tenant en `ReadModelProjector`.

### 7. Auditoría Funcional del Backend (5 Fases) y Calidad
- Remediación de **17 defectos críticos** en 5 bloques secuenciales:
  1. Transacciones faltantes con RLS activo y apagado limpio del bucle de Outbox.
  2. Reordenamiento de idempotencia antes de DLT en ingesta Kafka para evitar pérdida irreversible de eventos.
  3. Aislamiento multi-tenant en consultas de reportes dinámicos y ordenamiento null-safe.
  4. Corrección de la trampa tri-valuada SQL `course_id = NULL` en alertas globales.
  5. Aislamiento de metadatos de overrides y particionado de Outbox por tenant.
- Pruebas unitarias, WireMock (clientes externos) y Testcontainers (PostgreSQL + Kafka), sosteniendo cobertura global **JaCoCo ≥ 90 %**, Checkstyle y PMD en verde.

---

## 5. Resumen de Trabajo Complementario en Frontend (Angular 22)

Aunque este repositorio contiene únicamente el microservicio Backend, los principales módulos que construí en paralelo en el Frontend Angular 22 incluyen:
- **Resiliencia HTTP y wire:** Interceptor de errores (`ErrorApi`/`ProblemDetail`), proxy local contra Gateway/Tailscale y blindaje contractual `snake_case`.
- **Gestión de Parámetros:** Editor visual tipado sin JSON crudo, drawer del UI-KIT, **`CourseParametersEditorComponent`** embebible (modo visual + JSON) y flujo de creación dinámica desde catálogo declarado.
- **Panel Docente (`16-teacher-panel`):** Semáforo de riesgo accesible WCAG AA, buscador por curso/legajo/nombre, ordenamiento por columnas y ficha detallada del estudiante.
- **Auditoría Unificada (`11-admin-audit`):** Búsqueda libre, ordenamiento en servidor, vistas tabla/cards, drawers de diff Antes/Después y exportación.
- **Dashboards, KPIs y Reportes:** Report Builder dinámico con plantillas, base de Consumo IA, tarjetas CSAT/NPS/Participación, Resumen Académico e Informes de Organización.
- **Settings y Preferencias Globales:** Branding multi-tenant (dominios, logo, favicon), idioma/formato regional y adopción transversal de modo de vista y tamaño de página por defecto.

---

## 6. Inventario de Migraciones Flyway Creadas (21 Vigentes)

| Migración | Descripción |
| :--- | :--- |
| `V1__create_outbox_message.sql` | Tabla base del Transactional Outbox |
| `V17__outbox_message_topic.sql` | Columna `topic` para ruteo multi-tópico del Outbox |
| `V27__reporting_source_contract_roadmap_topic.sql` | Alineación del topic `roadmap.events` en contratos de lectura |
| `V32__par09_prd_level_curve.sql` | Curva de 10 niveles de `PAR-09` alineada al PRD |
| `V33__integer_parameters_whole_numbers.sql` | Normalización entera de `PAR-12` y parámetros `INTEGER` |
| `V39__git_integration_global_repository.sql` | Esquema de integración global con GitHub App |
| `V41__sys06_institutional_domain.sql` | Parámetro de sistema `SYS-06` (dominio institucional) |
| `V42__sys06_institutional_domains_array.sql` | Evolución de `SYS-06` a arreglo JSON multi-dominio |
| `V43__par27_trusted_devices_max.sql` | Parámetro `PAR-27` (dispositivos de confianza) |
| `V44__sys07_organization_logo.sql` | Parámetro `SYS-07` (logotipo organizacional) |
| `V47__parameter_catalog_capabilities.sql` | Catálogo declarado y capacidades por microservicio |
| `V52__parameter_catalog_market_producer_alias.sql` | Alias de productor en semilla del catálogo dinámico |
| `V53__sys08_organization_favicon.sql` | Parámetro `SYS-08` (favicon organizacional) |
| `V151__organization_configuration_overrides.sql` | Overrides de configuración por organización |
| `V154__manual_alert_organization_scope.sql` | Alcance multi-organización en alertas manuales |
| `V162__reporting_survey_nps_and_participation.sql` | Columnas de NPS y participación en resúmenes de encuestas |
| `V176__export_job_organization_summary_type.sql` | Tipo de exportación `ORGANIZATION_SUMMARY` |
| `V178__administration_audit_entry.sql` | Tabla única *append-only* `administration.audit_entry` + índices + triggers |
| `V179__administration_audit_entry_backfill.sql` | Backfill enmascarado del historial de parámetros |
| `V180__audit_course_events_backfill.sql` | Backfill de eventos de gobierno de cursos |
| `V181__course_organization_invalidation.sql` | Saneamiento de ownership de cursos y matrículas en reporting |
