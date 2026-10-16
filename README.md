# BackOffice · Tema 12 — TPI (Grupo 2W2-G06)

Trabajo Práctico Integrador de **Programación IV / Metodología de Sistemas II** (UTN · FRC · TUP), año 2026.

Microservicio **Backoffice**: administra la configuración global de la plataforma (parámetros PAR-01..23), gobierna los modelos de IA y expone reportes/analítica, consumiendo datos de los demás módulos del proyecto. Es **consumidor puro**: no implementa cursos, desafíos ni usuarios (esos dominios son de otros equipos).

## Stack

Java 21 · Spring Boot 4.0.0 · Maven (**mono-módulo**) · PostgreSQL (**1 datasource, 2 esquemas**: `administration` / `reporting`) · Kafka (Outbox + idempotencia) · Eureka Discovery Client · Flyway · Testcontainers · GitHub Actions (CI) · Checkstyle + PMD.

Paquete base: `ar.edu.utn.frc.tup.p4`.

## Estructura de paquetes

El código se organiza por **bounded context** (reflejando los 2 esquemas de base de datos), cada uno con sus propias capas:

```
ar.edu.utn.frc.tup.p4/
├── administration/          # Esquema `administration`: parámetros globales, proveedores LLM
│   ├── controllers/
│   ├── services/            # interfaz
│   │   └── impl/            # implementación
│   ├── repositories/
│   ├── entities/
│   ├── dtos/
│   ├── mappers/
│   └── exceptions/
├── reporting/                # Esquema `reporting`: ingesta, read models, reportes
│   └── (misma división por capas)
├── common/                   # Compartido entre esquemas (ej. ErrorApi)
├── configs/                  # Beans de configuración (Kafka, Security, OpenAPI, etc.)
├── controllers/              # Endpoints transversales no ligados a un esquema (ej. Ping/health)
└── Application.java
```

Las carpetas concretas se crean a medida que cada historia las necesita (no se generan vacías).

## Cómo levantar en desarrollo

> 📖 **Guía completa y detallada**: Consultar [`DEVELOPMENT.md`](DEVELOPMENT.md) para ver la guía completa con escenarios, puertos, acceso a BD y troubleshooting.

### Perfil `dev` — H2 en memoria (sin Docker, para desarrollo rápido)

```bash
./mvnw spring-boot:run "-Dspring-boot.run.profiles=dev"
```

- Base de datos **H2 en memoria** (`spring.jpa.hibernate.ddl-auto=create-drop`): se recrea en cada arranque.
- Consola H2: [http://localhost:8080/h2-console](http://localhost:8080/h2-console) (JDBC URL `jdbc:h2:mem:testdb`, usuario `sa`, sin password).
- Swagger: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)

### Perfil `prod` — PostgreSQL vía variables de entorno

Sin valores por defecto: el servicio **no arranca** si falta alguna variable obligatoria (o llega vacía): `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `GATEWAY_URL`, `EUREKA_URL` (salvo `EUREKA_CLIENT_ENABLED=false`) y `GATEWAY_SHARED_SECRET` (debe existir; vacía es válida). Detalle en [`DEVELOPMENT.md`](DEVELOPMENT.md#perfiles-dev-y-prod). El perfil nunca va hardcodeado en el jar: lo define el compose con `SPRING_PROFILES_ACTIVE`.

```bash
./mvnw spring-boot:run "-Dspring-boot.run.profiles=prod"
```

### Entorno completo con Docker Compose (PostgreSQL + Kafka + app)

> ⚠️ **Pendiente (tarea I0b):** `.compose/docker-compose.yml` todavía no está configurado. Esta sección se completa cuando esa tarea cierre.

## Flujo de ramas (obligatorio)

```
feature/<algo> o fix/<algo>  (desde develop)
      │ PR con ≥1 review
      ▼
   develop   ← se integra el trabajo del sprint
      │ (release)
      ▼
release/* / hotfix/*  →  main
```

El workflow `branching-name-check` de cátedra rechaza cualquier combinación rama/destino que no siga este esquema. Commits en formato convencional (`feat:`, `fix:`, `chore:`, etc.), sin `Co-Authored-By`.

## Comandos de calidad

Ver [`COMMANDS.md`](COMMANDS.md): Javadoc, PMD (`pmd:pmd`/`pmd:cpd`), tests (`mvn test`), verificación completa (`mvn verify`) y reporte de Checkstyle. Correr todo antes de cada push.

## Equipo

Grupo **2W2-G06** — 10 integrantes, división por capas (BACK + FRONT + TEST + REV + DOC). Detalle de tareas y responsables por sprint en el repo de planificación del equipo (`Backoffice-TPI/plan/`).
