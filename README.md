# 🏛️ Gamified Learning Platform — Backoffice & Governance Microservice

> **Portfolio Edition (Sanitized Team Repository)**  
> **Role:** Full-Stack Developer & Technical Lead (de facto) — **Luciano Paz**  
> **Companion Frontend Repository:** 👉 **[`gamified-learning-backoffice-fe`](https://github.com/111067-Paz/gamified-learning-backoffice-fe)** *(Angular 22 · Standalone · Signals · Vertical Slices)*  
> **Stack:** `Java 21` · `Spring Boot 4.0.0` · `PostgreSQL 16 (Multi-Schema + RLS)` · `Flyway` · `Apache Kafka (Transactional Outbox)` · `Spring Security` · `OpenAPI 3` · `Testcontainers` · `WireMock` · `Docker Distroless` · `JaCoCo ≥ 90%`  
> **Releases:** `v1.0.0` → `v3.2.0` (Septiembre – Noviembre 2026)

> [!NOTE]
> ### 🔒 Nota de Privacidad y Transparencia del Historial
> Este repositorio es un **espejo sanitizado para portafolio** del microservicio **Backoffice (Tema 12)** desarrollado en equipo dentro de una plataforma distribuida de aprendizaje gamificado compuesta por **12 equipos de microservicios** (UTN FRC, 2026).
> - Se preserva el **historial real de commits y releases (`v1.0.0` a `v3.2.0`)** para que cualquier evaluador o recruiter pueda inspeccionar la evolución real de la arquitectura, el estilo de código, la disciplina de testing y los commits.
> - Para proteger la privacidad de los demás integrantes, sus identidades fueron anonimizadas como `Team Member 01..N` y se removieron archivos de gestión interna, referencias a repositorios privados e infraestructura de red privada.
> - **Para ver el detalle completo y verificable de mi labor individual (Backend + Frontend):** 👉 [**`MY_CONTRIBUTIONS.md`**](./MY_CONTRIBUTIONS.md)

### Inspeccionar mis commits directamente en Git

```bash
# Resumen de commits no-merge por autor en main
git shortlog -sn --no-merges main

# Listar todos mis commits propios (sin merges)
git log --author="Luciano Paz" --no-merges --oneline

# Ver mi evolución por release
git tag -l --sort=creatordate
```

---

## 1. Visión General del Microservicio

El **Backoffice** es el **centro de gobernanza, configuración multi-tenant, auditoría y observabilidad analítica** de la plataforma:

```mermaid
flowchart LR
    subgraph BO["🏛️ Backoffice Service"]
        A["⚙️ 1. Configurar<br/>Parámetros & Settings"]
        B["🤖 2. Gobernar IA<br/>Fachada sobre Motor LLM"]
        C["🛡️ 3. Auditar & Observar<br/>Auditoría Única + Reporting RLS"]
    end

    subgraph EXT["🌐 Ecosistema de Microservicios"]
        D["Microservicios Consumidores"]
        E["Servicio LLM"]
        F["Cursos, Desafíos, Banco, Roadmap"]
    end

    A -->|"Transactional Outbox + Kafka"| D
    B <-->|"REST M2M"| E
    F -->|"Eventos Kafka (Ingesta Idempotente)"| C
```

1. **Configuración y Parámetros Dinámicos (`administration`):** Gobierna parámetros globales y de curso (`PAR-01..27`), configuración institucional/branding multi-tenant (`SYS-01..08`), catálogo declarado por microservicios y validación por estrategia. Cada cambio genera historial versionado y se propaga vía **Transactional Outbox → Apache Kafka**.
2. **Gobernanza de IA (`administration` ⇄ Servicio LLM):** Fachada administrativa M2M para proveedores, credenciales (*write-only*), modelos evaluadores y calibración institucional sin duplicar estado operativo ajeno.
3. **Auditoría Unificada de Organización (`administration.audit_entry`):** Tabla única *append-only* con triggers en PostgreSQL, sanitización de secretos, proyección de acciones propias, eventos de cursos y eventos de credenciales de IA, con búsqueda, ordenamiento en servidor y exportación (`CSV`/`PDF`/`XLSX`).
4. **Analítica, Riesgo Académico y Reporting (`reporting`):** Consumidor puro de eventos de dominio (`challenges.events`, `courses.events`, `accounting.events`, `llm.events`, `roadmap.events`) con proyección a *Read Models*, **PostgreSQL Row-Level Security (RLS)** por organización y pertenencia docente, alertas sostenidas, encuestas CSAT/NPS e informes ejecutivos PDF.

---

## 2. Arquitectura y Bounded Contexts

El microservicio usa **un único datasource PostgreSQL** separado en **dos esquemas lógicos** bajo **Clean Architecture**:

```text
src/main/java/ar/edu/utn/frc/tup/p4
├── administration/   ← Esquema 'administration': parámetros, settings, outbox, auditoría unificada, fachada IA, Git App
├── reporting/        ← Esquema 'reporting' (RLS): consumidores Kafka, read models, panel docente, alertas, CSAT/NPS, reportes PDF/CSV/XLSX
├── common/           ← Contratos transversales, RFC 9457 ProblemDetail, clientes M2M
├── configs/          ← Seguridad por headers del Gateway, Kafka, OpenAPI, Multi-Tenant context, Scheduling
└── controllers/      ← Health / endpoints transversales
```

### Patrones de Ingeniería Aplicados
- **Transactional Outbox con orden estricto por clave:** La mutación de negocio y el registro en `administration.outbox_message` se persisten en la misma `@Transactional`; el publisher garantiza el orden por `partition_key` sin bloquearse ante `DEAD_LETTER`.
- **Ingesta Kafka Idempotente + DLT:** Deduplicación transaccional en `reporting.processed_event` y ruteo de payloads malformados a Dead Letter Topics sin contaminar la idempotencia.
- **Seguridad Multi-Tenant + PostgreSQL RLS:** Autorización basada en headers verificados del API Gateway, permisos granulares (`@RequirePermission`) y políticas RLS activas en PostgreSQL verificadas con **Testcontainers**.
- **Contrato HTTP/Kafka estricto en `snake_case` + RFC 9457 `ProblemDetail`:** Validado por tests contractuales automatizados (`SnakeCaseContractTest`).
- **Calidad automatizada:** Gate estricto de **Checkstyle**, **PMD** y **JaCoCo ≥ 90 %** (más de **143.000 líneas de tests** entre unitarios, WireMock y Testcontainers PostgreSQL/Kafka).

---

## 3. Cómo levantar el proyecto en local

> Ver detalles completos de perfiles y variables en [`DEVELOPMENT.md`](./DEVELOPMENT.md) y comandos de diagnóstico en [`COMMANDS.md`](./COMMANDS.md).

### Infraestructura local con Docker Compose (PostgreSQL 16 + Kafka KRaft)

```bash
cd .compose
cp .env.example .env
docker compose up -d postgres kafka
```

### Ejecutar el microservicio (`dev`)

```bash
./mvnw spring-boot:run "-Dspring-boot.run.profiles=dev"
```

- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **Health Check:** `http://localhost:8081/actuator/health`

### Ejecutar el Quality Gate completo (Tests + Checkstyle + PMD + JaCoCo ≥ 90 %)

```bash
./mvnw clean verify
```

---

## 4. Ecosistema Full-Stack y Documentación Técnica

- **Frontend Angular 22 (módulo Backoffice extraído):** 👉 **[`111067-Paz/gamified-learning-backoffice-fe`](https://github.com/111067-Paz/gamified-learning-backoffice-fe)**
- **[`MY_CONTRIBUTIONS.md`](./MY_CONTRIBUTIONS.md):** Informe detallado y trazable de mi labor como Desarrollador Full-Stack y Referente Técnico a lo largo de las 5 etapas del proyecto.
- **[`DEVELOPMENT.md`](./DEVELOPMENT.md):** Guía técnica de ejecución, perfiles, variables de entorno y arquitectura operativa.
- **[`COMMANDS.md`](./COMMANDS.md):** Comandos de verificación, pruebas y reportes de calidad.
- **[`docs/openapi/`](./docs/openapi/):** Especificaciones OpenAPI 3 de los módulos de administración y reporting.
- **[`docs/backend/`](./docs/backend/)** y **[`docs/app_doc/`](./docs/app_doc/):** Documentación técnica de diseño y diagramas.
