# 01 — Overview del BackOffice

> Este documento describe **lo que está implementado y mergeado en `develop`** al 23/10/2026
> (`b59b61eb`). No es la propuesta original: si algo se diseñó y no se construyó, no aparece acá.

## Qué es

El **Backoffice** (Tema 12) es el microservicio de **gobernanza y analítica institucional** de la
Plataforma de Aprendizaje Gamificado. Es un **único servicio desplegable** (`backoffice-service`)
con **dos esquemas lógicos** en la misma base PostgreSQL:

| Esquema | Responsabilidad |
|---|---|
| `administration` | Parámetros globales (PAR-01..27), definiciones dinámicas, parámetros de sistema (SYS-01..07), gobernanza de LLM, integración Git por organización, outbox e idempotencia |
| `reporting` | Ingesta de eventos de otros temas, read model por cohorte, riesgo, reportes dinámicos, plantillas, exportaciones, alertas, CSAT y frescura |

## Alcance implementado

### 1. Parámetros y configuración

- Registro versionado de **PAR-01..27** (semilla en migraciones Flyway), con historial por versión
  y publicación de `GLOBAL_CONFIGURATION_CHANGED` por outbox.
- **Definiciones dinámicas** de parámetros (`parameter_definition`): un ADMIN puede declarar un
  parámetro nuevo con tipo, reglas de validación, valor por defecto y microservicio dueño.
- **Capacidades declaradas** (`parameter_capability`, contrato `contratos-kafka` v11): cada
  microservicio declara qué parámetros puede leer; el Backoffice valida y publica el catálogo.
- **Defaults por curso**: valores sugeridos por parámetro para el panel de curso, con validación
  previa (`POST /parameters/{key}/validate`).
- **Parámetros de sistema** (`SYS-01..07`): idioma, zona horaria, formato de fecha/hora, locale
  numérico, límites de reportes y logotipo institucional.

### 2. Gobernanza de LLM (fachada ADMIN sobre T07)

- Proveedores y **credenciales** (los secretos viven fuera del servicio; la API solo expone
  identificador, nombre y estado).
- **Modelos evaluadores**: alta, activación, baja lógica y consulta del modelo activo.
- **Golden set y calibración institucional**: el Backoffice **no calcula ni invoca LLMs**; expone
  perfil, corridas y estado de calibración del modelo activo tal como los reporta T07.

### 3. Contratos de lectura, ingesta y frescura

- Registro de **contratos de lectura** por tema (`source_contract`) con topic, mecanismo, eventos y
  estado del acuerdo.
- **Consumidores Kafka** de `challenges.events`, `courses.events`, `accounting.events`,
  `roadmap.events`, `llm.events`, más el catálogo declarado en los topics de dominio.
- Deduplicación por `eventId` (`processed_event`), contadores por fuente (`ingestion_counter`),
  almacenamiento del sobre (`ingested_event`) y **DLT** para eventos malformados.
- Endpoints de **frescura** (`/reports/health/freshness`) y de **últimos eventos ingeridos**
  (`/reports/ingestion/events`).

### 4. Analítica, panel docente y reportes

- **Read model por cohorte** (`cohort_roster`, `student_activity_summary`) con semáforo de riesgo
  RED/YELLOW/GREEN y RLS por curso.
- **Panel docente**: `GET /reports/courses/{courseId}/teacher`.
- **Reportes dinámicos**: catálogo cerrado de métricas, ejecución con filtros y paginación,
  plantillas guardadas y favoritos.
- **Exportaciones asíncronas** (`COHORT_SUMMARY`, `TEACHER_PANEL`, `DYNAMIC_METRICS`,
  `PARAMETERS_AUDIT`, `AI_CONSUMPTION_METRICS`, `STUDENTS_AT_RISK`) en CSV, PDF o XLSX, con
  notificación `EXPORT_READY` y descarga con vencimiento.
- **Alertas**: umbrales configurables (`FAILURE_RATE`, `INACTIVITY_DAYS`, `HIGH_RISK_STUDENTS_RATE`,
  `DROPOUT_RATE`, `CSAT_SATISFACTION`, `CSAT_DETRACTORS`), evaluación programada cada 15 minutos,
  resolución, notificación a alumnos y **alertas manuales** por curso.
- **KPIs CSAT**: por curso y de plataforma, con muestra mínima y distribución; exportables.

### 5. Auditoría administrativa

- Acciones auditadas: `PARAMETER_CHANGED`, `PARAMETER_DEFINITION_CREATED`,
  `SYSTEM_SETTING_CHANGED`.
- Se publican a **`identity.audit.events`** (T01 las persiste) y se consultan localmente con
  `GET /audit` (solo ADMIN), con filtros por recurso, actor, tipo de evento y rango temporal.

## Fuera de alcance

El Backoffice **no implementa** identidad, autenticación, 2FA, gestión de cuentas ADMIN, cursos,
cohortes, matrículas, desafíos, prácticas, economía (banco/mercado), notificaciones ni evaluación
con LLM. Esos dominios pertenecen a otros temas:

| Tema | Rol del Backoffice |
|---|---|
| T01 Usuarios/Identidad | Consume identidad por headers del Gateway y emite auditoría |
| T02 Cursos | Lee padrón, pertenencia docente y encuestas (contratos C3) |
| T03 Desafíos | Consume resultados de desafíos |
| T05 Prácticos | Consume eventos de prácticas (detrás de flag) |
| T07 Evaluación LLM | Fachada ADMIN; T07 ejecuta y decide la calibración |
| T08 Banco | Consume transacciones económicas (detrás de flag) |
| T10 Roadmap | Consume progreso/promoción/abandono |
| T11 Notificaciones/Kafka | Provee el clúster y los topics; recibe `notifications.events` |

## Roles de la plataforma

Los roles llegan desde el Gateway de T01 y el Backoffice **autoriza localmente**:

| Rol | Uso en el Backoffice |
|---|---|
| `ADMIN` | Parámetros, definiciones, sistema, LLM, Git de su organización, auditoría, umbrales, reportes y exportaciones |
| `PROFESSOR` | Lectura de parámetros y reportes, panel docente, alertas propias del curso, exportaciones |
| `GESTOR`, `STUDENT` | Reconocidos por el filtro, sin endpoints habilitados en este servicio |
| `MS` | Token de servicio; accede a parámetros con scope y al repositorio Git de una organización con scope |

## Stack real

| Componente | Versión / decisión |
|---|---|
| Java | 21 |
| Spring Boot | 4.0.0 (mono-módulo Maven) |
| Persistencia | Spring Data JPA + Hibernate (`ddl-auto=validate`) |
| Migraciones | Flyway, esquemas `administration` y `reporting` |
| Base de datos | PostgreSQL 16 |
| Mensajería | Apache Kafka (Spring Kafka) + Transactional Outbox |
| Discovery | Eureka Discovery Client (`backoffice-service`) |
| Seguridad | Spring Security; autenticación delegada al Gateway de T01 |
| API docs | SpringDoc OpenAPI 3 (`/swagger-ui.html`, `/v3/api-docs`) |
| Mapeo | ModelMapper (bean único) |
| Exportación | OpenPDF (PDF) y Apache POI (XLSX), CSV nativo |
| Tests | JUnit 5, Mockito, Spring Boot Test, Testcontainers (PostgreSQL y Kafka), WireMock |
| Calidad | Checkstyle, PMD 3.26.0, JaCoCo (umbral 90 %) |

## Documentos relacionados

- Arquitectura y capas: [`02-arquitectura.md`](02-arquitectura.md)
- Módulos internos y responsabilidades: [`03-microservicios.md`](03-microservicios.md)
- Tablas y migraciones: [`04-modelo-datos.md`](04-modelo-datos.md)
- Inventario de endpoints: [`05-endpoints.md`](05-endpoints.md)
- Patrones usados: [`06-patrones.md`](06-patrones.md)
- Seguridad: [`07-seguridad.md`](07-seguridad.md)
- Eventos: [`08-eventos-kafka.md`](08-eventos-kafka.md)
- Despliegue: [`09-despliegue.md`](09-despliegue.md)
