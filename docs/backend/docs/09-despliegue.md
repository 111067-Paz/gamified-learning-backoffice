# 09 — Despliegue, empaquetado y entornos

> Estado al 02/11/2026 (`develop`, `cc5c1dfb`). Un solo microservicio, un solo artefacto y tres formas de
> correrlo: IDE con perfil `dev`, `.compose` (infra local) y `.tpi/platform` (red de la
> plataforma).

## El repositorio

Mono-módulo Maven. **No** hay POM padre con módulos, ni gateway propio, ni Eureka propio, ni
Config Server: el Gateway, Eureka, Kafka y el catálogo de topics son de otros temas.

```text
tpi-backoffice/
├── pom.xml                 ← único POM (artifactId tpi-backoffice, Spring Boot 4.0.0)
├── mvnw / mvnw.cmd / .mvn/ ← Maven Wrapper
├── Dockerfile              ← imagen distroless
├── .dockerignore
├── .code_quality/          ← reglas de Checkstyle y PMD
├── .compose/               ← Postgres + Kafka locales + el servicio
├── .tpi/platform/          ← plantilla para correr en la red de la plataforma
├── tpi-integration.yml     ← registro del micro para el levantar-micro
├── .github/workflows/      ← verify, branching-name-check, build-and-push
├── docs/                   ← esta documentación
└── src/main/java/ar/edu/utn/frc/tup/p4/
```

| Dato | Valor |
|---|---|
| Java | 21 |
| Spring Boot | 4.0.0 |
| Artefacto | `tpi-backoffice`, jar ejecutable en `target/` |
| `spring.application.name` | `backoffice-service` |
| Puerto HTTP | `8080` (`SERVER_PORT`) |
| Puerto de management | `8081` (`MANAGEMENT_PORT`) |
| Base de datos | PostgreSQL 16, **1 datasource**, esquemas `administration` y `reporting` |
| Migraciones | Flyway, `classpath:db/migration` |

## Imagen Docker

`Dockerfile` es de **una sola etapa** sobre `gcr.io/distroless/java21-debian12:nonroot`:

```dockerfile
FROM gcr.io/distroless/java21-debian12:nonroot
ARG JAR_FILE=target/*.jar
COPY ${JAR_FILE} /app.jar
CMD ["/app.jar"]
```

- El jar se construye **antes** (`mvn package`); la imagen no compila.
- Corre como usuario `nonroot`, sin shell: no se puede entrar al contenedor a depurar.
- El `Dockerfile` no declara `EXPOSE`; el puerto lo publica el compose.
- `.dockerignore` excluye `.git`, `.github`, `src` y todo `target/` salvo el jar.

Para levantar en local:

```bash
mvn -B package -DskipTests
docker build -t backoffice-service .
```

## Los tres entornos

| Entorno | Cómo se levanta | Perfil | Base | Kafka |
|---|---|---|---|---|
| IDE / tests | `mvn spring-boot:run -Dspring-boot.run.profiles=dev` | `dev` | Postgres de `.compose` en `localhost:5432` | `localhost:9094` |
| `.compose` | `docker compose -f .compose/docker-compose.yml up -d` | `prod` (por defecto) | contenedor `postgres` | contenedor `kafka` |
| Plataforma | `./up.sh local` o `./up.sh mesh` en `.tpi/platform` | `prod` | `<segmento>-db` en red interna | `event-bus` o el broker de la plataforma |

## Perfiles `dev` y `prod`

**`application.properties`** (siempre) no fija perfil: lo define `SPRING_PROFILES_ACTIVE` o la
línea de comandos. Ahí viven Flyway, Kafka, Eureka, actuator, los flags de ingesta y todas las
integraciones.

**`application-dev.properties`**

- Postgres en `localhost:5432`, usuario/clave `postgres/postgres` por defecto.
- `spring.jpa.show-sql=true`.
- `spring.flyway.baseline-on-migrate=true` y `out-of-order=true` para no bloquearse con PRs en
  paralelo.
- Eureka apagado (`eureka.client.enabled=${EUREKA_ENABLED:false}`).
- Kafka en `localhost:9094` (listener host del contenedor).

**`application-prod.properties`**

- **Sin defaults** para datasource y Kafka: se toman de `SPRING_DATASOURCE_*` o `DB_*`.
- Flyway **estricto**: `baseline-on-migrate=false`, `out-of-order=false`.
- `spring.jpa.hibernate.ddl-auto=validate` (Flyway migra antes; Hibernate solo valida).
- Access log a stdout con `%{ms}T` y `X-Request-Id`.
- `spring.kafka.bootstrap-servers=${SPRING_KAFKA_BOOTSTRAP_SERVERS}` sin fallback.
- `eureka.client.service-url.defaultZone=${EUREKA_URL}` y
  `app.integration.gateway.base-url=${GATEWAY_URL}`.
- `spring.sql.init.mode=never`: los datos semilla vienen solo de Flyway.

`ProdRequiredSettingsConfig` (`@Profile("prod")`) corre como `BeanFactoryPostProcessor` y
**frena el arranque** si falta alguno de estos, nombrando la variable pero nunca su valor:

| Setting | Variables aceptadas |
|---|---|
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` o `DB_URL` |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` o `DB_USER` |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` o `DB_PASSWORD` |
| `spring.kafka.bootstrap-servers` | `SPRING_KAFKA_BOOTSTRAP_SERVERS` |
| `app.integration.gateway.base-url` | `GATEWAY_URL` |
| `app.security.gateway.shared-secret` | `GATEWAY_SHARED_SECRET` (debe **existir**; vacía es válida) |
| `eureka.client.service-url.defaultZone` | `EUREKA_URL`, solo si el cliente Eureka está encendido |

## Variables de entorno

Las de arranque obligatorio en `prod` están en la tabla anterior. El resto son opcionales y
tienen default en el código.

### Infraestructura y red

| Variable | Default | Para qué |
|---|---|---|
| `SERVER_PORT` | `8080` | Puerto HTTP |
| `MANAGEMENT_PORT` | `8081` | Puerto de actuator (health, prometheus) |
| `SPRING_PROFILES_ACTIVE` | — | `dev` o `prod` |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | — (obligatoria en `prod`; `dev` usa `localhost:9094`) | Brokers |
| `EUREKA_URL` | `http://localhost:8761/eureka/` | Eureka |
| `EUREKA_REGISTER` / `EUREKA_FETCH` | `true` / `false` | Registro y lectura del registro |
| `APP_INSTANCE_ID` | `backoffice-service:<port>` | `eureka.instance.instance-id` |
| `GATEWAY_URL` | `http://localhost:8080` | Base del Gateway para llamadas salientes |
| `GATEWAY_SHARED_SECRET` | vacío | Activa el chequeo de origen del Gateway |
| `DB_POOL_MAX_SIZE` | `34` | Pool de Hikari |
| `SCHEDULING_POOL_SIZE` | `6` | Hilos de tareas programadas |
| `ACCESS_LOG_ENABLED` | `true` (prod) | Access log de Tomcat |

### Flags de ingesta y proyección

| Variable | Default | Efecto |
|---|---|---|
| `INGESTION_T08_ENABLED` | `false` (`true` en el perfil `prod` y en `.tpi/platform`) | `accounting.events` |
| `INGESTION_T07_ENABLED` | `false` (`true` en el perfil `prod` y en `.tpi/platform`) | `llm.events` |
| `INGESTION_T10_ENABLED` | `false` (`true` en el perfil `prod` y en `.tpi/platform`) | `roadmap.events` (contrato `roadmap-events-v1` de tpi-roadmap#360) |
| `INGESTION_T05_ENABLED` | `false` (`true` en el perfil `prod` y en `.tpi/platform`) | Eventos de T05 por `challenges.events` (tpi-practical-challenge#337) |
| `INGESTION_T05_EVENT_TYPES` | vacío (en el perfil `prod`: `ATTEMPT_FINALIZED,CHALLENGE_CORRECTED,PRACTICAL_CONTENT_PERSISTED`) | Lista blanca de T05; `CHALLENGE_GRADE_RECTIFIED` queda afuera |
| `INGESTION_T02_COHORT_ARCHIVED_ENABLED` | `false` (`true` en el perfil `prod`) | Conteos de estado académico final de `COURSE_COHORT_ARCHIVED` de T02 (tpi-course#289); sin ella, las tasas de promoción y de abandono del constructor salen vacías. Apagada, el evento se ignora sin registrarlo ni contarlo, así que prenderla **antes** de que Cursos despliegue el campo evita perder cohortes archivadas |
| `REPORTING_PRACTICE_SYNC_ENABLED` | `false` en todos los perfiles | Refresco de los conteos de intentos de cada curso desde `GET /api/practical-challenge/courses/{courseId}/attempts/summary` de T05 (tpi-practical-challenge#293) cada 30 minutos (`REPORTING_PRACTICE_SYNC_CRON`); alimenta «Entregas tardías» del constructor, que sin él sale vacía; prenderla sola no muestra la métrica, porque el catálogo la ofrece recién cuando una migración marque el contrato de T05 como acordado (ver «05-endpoints»). Otras variables: `REPORTING_PRACTICE_SYNC_LOCK_AT_MOST_FOR` (`PT20M`, debe superar lo que dura la corrida más lenta, que el log informa) y `REPORTING_PRACTICE_FRESHNESS_THRESHOLD_MINUTES` (`90`, minutos tras los cuales los conteos figuran como `stale`). Arrancar con ella prendida exige el cliente de servicio aprovisionado (`app.integration.service-client.*`) y que T05 acepte el token (`T05_SUMMARY_SCOPE`, por defecto `practical-challenge.course-attempt-summaries.read`, el alcance de servicio de T05, distinto del permiso de persona: tpi-system-compose#387); si T05 contesta 401/403 o no responde, la corrida termina y reintenta a la siguiente, y queda en el log |
| `INGESTION_T02_SURVEY_ENABLED` | `false` (`true` en el perfil `prod` y en `.tpi/platform`) | `SURVEY_SUBMITTED` y `SURVEY_SUMMARY_CLOSED` de T02 en `courses.events`; sin ella, las cuatro métricas de encuesta del constructor de reportes salen vacías. Apagada, esos eventos se ignoran sin registrarlos ni contarlos (ver «Reingestar») |
| `REPORTING_PROJECTION_ENABLED` | `true` | Job de proyección al read model |
| `REPORTING_ORGANIZATION_ATTESTATION_ENABLED` | `true` | Registro de la organización atestiguada por el Gateway (`07-seguridad.md`) |
| `REPORTING_PROJECTION_T02_ROSTER_ENABLED` | `false` | Padrón de T02 en vez de derivarlo de T03 |
| `REPORTING_PROJECTION_FIXED_DELAY_MS` | `60000` | Frecuencia de proyección |
| `REPORTING_RISK_REFRESH_MS` | `3600000` | Refresco periódico de riesgo |
| `PARAMETERS_CATALOG_CONSUMER_ENABLED` | `false` (aplicación); `true` en `.tpi/platform/docker-compose.yml` | Consumidor de `PARAMETER_CATALOG_DECLARED`; con la plataforma los topics ya están provisionados, fuera de ella habilitar explícitamente desde el entorno |
| `PARAMETERS_CATALOG_TOPICS` | Lista de topics de dominio | Topics en los que se reciben declaraciones de catálogo; se puede acotar por entorno |

**Desde dónde consume la ingesta:** los listeners de `reporting` no fijan `auto.offset.reset`, así que rige el default de Kafka (`latest`). Un consumer group que nunca leyó un topic arranca en el final de la partición y no consume el backlog: solo entran los eventos publicados después de la suscripción. Un grupo que ya tenía offset confirmado en ese topic retoma desde ahí. El estado previo no se pierde: las vidas se siembran por REST (`REPORTING_T08_LIVES_ENABLED`) y cada evento posterior pisa esa fila con el saldo que manda T08; los demás paneles muestran lo que llega desde que la fuente está prendida.

**Reingestar** eventos que llegaron con la fuente apagada (hoy, los de encuesta de T02). Un evento que se ignora por la bandera no queda en `processed_event` ni en `ingested_event` ni suma al monitor, así que su reenvío con la fuente prendida se acepta. Los que llegaron **antes** de ese comportamiento sí quedaron registrados y su reenvío se descartaría como duplicado. Para recuperarlos:

1. Desplegar la versión que ignora el evento sin registrarlo y tener la fuente prendida.
2. Ver si hay eventos viejos: `SELECT count(*) FROM reporting.ingested_event WHERE event_type = 'SURVEY_SUMMARY_CLOSED';`. Si da 0, ir al paso 4.
3. Borrar **una sola vez por entorno** sus filas de deduplicación, en una transacción y comprobando el conteo:
   ```sql
   BEGIN;
   SELECT count(*) FROM reporting.processed_event
    WHERE consumer = 'courses-lifecycle-consumer' AND event_type = 'SURVEY_SUMMARY_CLOSED';
   DELETE FROM reporting.processed_event
    WHERE consumer = 'courses-lifecycle-consumer' AND event_type = 'SURVEY_SUMMARY_CLOSED';
   -- El DELETE tiene que informar el mismo número que el SELECT; si no, ROLLBACK.
   COMMIT;
   ```
   Solo toca el registro de deduplicación de un consumidor y un tipo de evento. `ingested_event` es de solo agregado y no se toca: el registrador no vuelve a guardar un evento que ya tiene. Es un hard delete, que `AGENTS.md` prohíbe en producción: probarlo antes en un entorno que no sea producción, exportar las filas antes de borrarlas y pedir el OK del equipo.
4. Reenviar los eventos: que T02 republique el resumen de cada cohorte cerrada (`POST /course-cohorts/{id}/survey/resend-summary`, ADMIN con `course.surveys.write`; hasta tpi-course#292 el `event_id` era fijo por cohorte y el reenvío chocaba con la unicidad de su outbox; con ese cambio cada envío lleva uno nuevo, así que ya no hace falta el borrado del paso 3 para reenviar, y la ingesta ignora el reenvío de una encuesta que ya está cerrada) o, para recuperar un tramo del tópico, reiniciar los offsets del consumer group (`ingestion.consumer.group-id`) sobre `courses.events`. Lo ya procesado se descarta como duplicado; lo demás entra.

Para las métricas del constructor alcanza con el resumen cerrado de cada cohorte: trae los conteos finales. Las respuestas sueltas (`SURVEY_SUBMITTED`) perdidas solo se recuperan con el reinicio de offsets, y esas métricas no las necesitan.

### Acceso a reportes e integraciones

| Variable | Default | Efecto |
|---|---|---|
| `REPORTING_RLS_ENABLED` | `true` | Aplica RLS por curso en cada transacción de reportes |
| `REPORTING_RLS_ROLE` | `backoffice_rls` | Rol usado por la RLS |
| `REPORTING_T02_MEMBERSHIP_ENABLED` | `true` | Pertenencia docente contra T02 (exige el secreto del cliente de servicio: sin él el arranque falla). Con `false` no se confirma ninguna membresía docente y se deniegan las lecturas de reportes que la requieren (quien tenga el permiso `backoffice.org-reports.read` no la necesita): el arranque lo avisa con un WARN y `/actuator/info` muestra `teacher_membership` (`enabled`, `source`) |
| `REPORTING_T08_LIVES_ENABLED` | `false` | Siembra REST de vidas; independiente de `INGESTION_T08_ENABLED` |
| `REPORTING_T08_LIVES_MAX_SEEDS` | `10` | Máximo de alumnos consultados a T08 por ejecución |
| `REPORTING_T08_LIVES_RESEED_AFTER` | `6h` | Reconsulta de siembras o alumnos rechazados |
| `REPORTING_T08_LIVES_NO_ACCOUNT_RETRY_AFTER` | `10m` | Reconsulta de alumnos sin cuenta |
| `REPORTING_T08_LIVES_FAILURE_BACKOFF` | `5m` | Pausa del curso ante falla de T08 |
| `REPORTING_T02_COURSE_CONFIG_ENABLED` | `false` | PAR-12 efectivo por cohorte desde T02 |
| `REPORTING_EXPORT_NAMES_ENABLED` | `false` | Nombres de alumnos, autores y cursos en los exports y en la proyección histórica de auditoría de cursos desde Usuarios y Cursos (#254); necesita `users.directory.by-ids` y `course.cohorts.read` |
| `AUDIT_COURSE_EVENTS_ENABLED` | `true` | Proyecta en `administration.audit_entry` los cinco eventos de gobierno de cursos de `courses.events` |
| `AUDIT_LLM_CREDENTIAL_EVENTS_ENABLED` | `true` | Proyecta en `administration.audit_entry` los seis eventos `PROVIDER_CREDENTIAL_*` de T07 en `llm.events` (requiere `INGESTION_T07_ENABLED=true`). A diferencia de cursos, estos eventos no se guardan en `ingested_event`: apagado se consumen y descartan sin recuperación local al reactivarlo |
| `REPORTING_ORGANIZATION_SUMMARY_COURSE_VERIFICATION` | `enforce` | Verifica en Cursos que cada curso del PDF de resumen de organización sea de la organización (sesión de organización y de plataforma): 404 o id no UUID da 403 `ORGANIZATION_MISMATCH`; Cursos caído, 5xx o sin token da 503. No depende de `REPORTING_EXPORT_NAMES_ENABLED`. Necesita el scope `course.cohorts.read` en las necesidades de `backoffice-service` del registro de tpi-system-compose y el secreto de servicio. `off` solo aplica a sesiones de organización (no llama a Cursos, registra un WARN y el PDF indica que los cursos no están verificados); para sesiones de plataforma `UnverifiedCourseOrganizationVerifier` responde siempre 503, por lo que `off` **no** mitiga la ausencia de `tpi-course#359` |
| `SERVICE_CLIENT_ID` / `APP_CLIENT_ID` | `backoffice-service` | Client credentials |
| `SERVICE_CLIENT_SECRET` / `APP_CLIENT_SECRET` | vacío | Secreto de servicio (Vault) |
| `T07_CLIENT_ENABLED` | `false` | Cliente real de T07 en vez de stubs |
| `GIT_APP_SLUG`, `GIT_FRONTEND_RETURN_URL` | vacío | GitHub App de la integración; `GIT_FRONTEND_RETURN_URL` es un origen desnudo (esquema, host y puerto opcional), nunca una ruta |
| `GIT_COURSE_CALLBACK_URL` | vacío | Callback de Cursos al que se reenvía (`302`) un `state` que no es de Backoffice. Vacío conserva el comportamiento previo; sin scopes nuevos, es un redirect del navegador |
| `AUTHZ_MODE` | `off` | Permisos de persona del `authz-starter`: `off` decide el rol legacy, `shadow` calcula permisos y loguea las diferencias (`authz.shadow.diff`), `on` decide por permisos. Se sube `off` → `shadow` → `on` |
| `USERS_AUTHZ_BASE_URL` | vacío | Ruta del Gateway hacia Users para `users.authz.read`; la inyecta el compose y se deja vacía con el modo `off` |
| `AUTHZ_CACHE_TTL` / `AUTHZ_CACHE_STALE_GRACE` | `PT60S` / `PT5M` | Vigencia y gracia de la caché de permisos |
| `AUTHZ_KAFKA_ENABLED` | `false` | Invalidación de la caché por `users.events`; queda apagada hasta aprovisionar el group id único por réplica |

> **Cuidado con las variables vacías.** Para Spring, una variable **presente pero vacía** no es
> "ausente": tapa el fallback `${APP_CLIENT_SECRET:}`. Por eso `SERVICE_CLIENT_SECRET` se declara
> sin valor por defecto en el compose: si no está en el `.env`, no existe en el contenedor.

### Clientes salientes, topics y otros parámetros con default

Estas variables tienen default en `application.properties` (salvo `POSTGRES_DB`, del perfil `dev`) y
casi nunca hace falta tocarlas; se listan para que el despliegue sepa qué puede sobrescribir.

| Variable | Por defecto | Para qué |
|---|---|---|
| `GATEWAY_CONNECT_TIMEOUT_MS` / `GATEWAY_READ_TIMEOUT_MS` | `3000` / `5000` | Timeouts (ms) del cliente que llama al Gateway |
| `GATEWAY_AUTH_HEADER` | `X-Gateway-Auth` | Nombre del header con el secreto compartido; solo rige si `GATEWAY_SHARED_SECRET` está definido |
| `EUREKA_PREFERRED_NETWORKS` | `100.` | Redes preferidas para registrar la instancia en Eureka (malla Tailscale) |
| `POSTGRES_DB` | `backoffice_db` | Nombre de la base del perfil `dev` |
| `SERVICE_TOKEN_PATH` | `/api/users/public/auth/token` | Ruta del Gateway donde se pide el token de servicio (client credentials) |
| `SERVICE_TOKEN_EXPIRY_SKEW_SECONDS` | `30` | Margen (s) con el que se renueva un token antes de su vencimiento |
| `INGESTION_GROUP_ID` | `tema-12-backoffice-group` | Group id de los consumidores de ingesta |
| `INGESTION_COURSES_EVENTS_TOPIC` / `INGESTION_CHALLENGES_EVENTS_TOPIC` | `courses.events` / `challenges.events` | Topics de Cursos (T02) y Desafíos (T03) |
| `INGESTION_ROADMAP_TOPIC` | `roadmap.events` | Topic de Roadmap (T10), contrato `roadmap-events-v1` |
| `INGESTION_LISTENER_MAX_RETRIES` / `INGESTION_LISTENER_RETRY_INTERVAL_MS` | `3` / `2000` | Un registro que falla se entrega de nuevo `max-retries` veces (4 entregas en total), separadas por el intervalo en ms, y después va a `<topic>.DLT` |
| `NOTIFICATIONS_TOPIC` | `notifications.events` | Topic de notificaciones de T11 al que el outbox envía, por ejemplo, `EXPORT_READY` |
| `REPORTING_T01_ORGANIZATION_NAME_ENABLED` | `false` | Lee de T01 el nombre de la organización para el encabezado de los PDF (`GET /api/users/organizations/{id}`). Apagada, el encabezado no lleva nombre y T01 no se llama |
| `T01_ORGANIZATION_SCOPE` / `T01_ORGANIZATION_PATH` | `users.organizations.read` / `/organizations/{organizationId}` | Scope y ruta con que se lee el nombre de la organización |
| `T01_ORGANIZATION_CACHE_TTL` / `T01_ORGANIZATION_FAILURE_TTL` | `10m` / `1m` | Cuánto se conserva un nombre leído y cuánto no se vuelve a preguntar tras un fallo |
| `T02_COHORT_SCOPE` / `T02_COHORT_PATH` | `course.cohorts.read` / `/course-cohorts/{courseCohortId}` | Scope y ruta con que se lee una cohorte en T02 |
| `T02_ORGANIZATION_COHORTS_PATH` | `/course-cohorts/by-organization` | Catálogo paginado de cohortes de la organización que lee el informe de Plataforma (#432), con el mismo scope `T02_COHORT_SCOPE` |
| `T05_BASE_PATH` / `T05_AUDIENCE` | `/api/practical-challenge` / `practical-challenge-service` | Cliente de Prácticos (T05): prefijo de rutas por el Gateway y audience del token |
| `T05_SUMMARY_PATH` | `/courses/{courseId}/attempts/summary` | Ruta del resumen de intentos de un curso |
| `T05_CONNECT_TIMEOUT_MS` / `T05_READ_TIMEOUT_MS` | `2000` / `5000` | Timeouts (ms) del cliente de T05 |
| `T05_MAX_READ_ATTEMPTS` / `T05_RETRY_BACKOFF_MS` | `2` / `200` | Intentos de lectura y espera (ms) entre reintentos |
| `T07_BASE_PATH` / `T07_AUDIENCE` | `/api/llm` / `llm-service` | Cliente de T07 (LLM): todas sus rutas cuelgan de `/api/llm` por el Gateway |
| `T07_CONNECT_TIMEOUT_MS` / `T07_READ_TIMEOUT_MS` | `3000` / `3000` | Timeouts (ms) del cliente de T07 |
| `T07_MAX_READ_ATTEMPTS` / `T07_RETRY_BACKOFF_MS` | `2` / `200` | Intentos de lectura y espera (ms) entre reintentos |
| `T07_SCOPE_GOLDEN_SET` | `llm.golden-set.manage` | Un scope por grupo de rutas de T07; se pide y se guarda un token por scope. Este cubre credenciales de proveedores, modelos evaluadores, adaptadores y calibraciones de curso |
| `T07_SCOPE_INSTITUTIONAL_CALIBRATION` | `llm.institutional-calibration.manage` | Scope de la calibración institucional |
| `T07_SCOPE_MODEL_ASSIGNMENT` | `llm.model-assignment.manage` | Scope de la asignación de modelos |
| `T07_SCOPE_RUBRIC_TEMPLATE` | `llm.rubric-template.manage` | Scope de las plantillas de rúbrica |
| `T07_ON_BEHALF_OF_ENABLED` | `false` | Habilita la delegación hacia T07: el token de servicio lleva el claim del actor delegado y la llamada el header `X-Delegated-User`. Un job, un servicio u otro rol nunca se delega |

## Flyway

- `spring.flyway.schemas=administration,reporting`, `default-schema=administration`.
- `locations=classpath:db/migration`, 63 migraciones hasta `V170` en `develop` (`cc5c1dfb`): hay
  huecos `V9..V13`, `V16`, `V49`, `V152`, `V158..V161`, `V163` y `V165`, y un salto de `V56` a
  `V150`. Ver `04-modelo-datos.md`.
- La historia de migraciones debe ser **la misma en todos los entornos**. Por eso `prod` prohíbe
  `out-of-order`: una migración con versión menor a la última aplicada **falla el arranque** en
  vez de colarse.
- `baseline-on-migrate=false` en `prod`: nunca se adopta en silencio un esquema sin historia.
- `.compose` y `.tpi/platform` corren el perfil `prod` pero **sí** pasan
  `SPRING_FLYWAY_OUT_OF_ORDER=true` y `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`, porque son
  entornos de desarrollo con PRs en paralelo. Un compose de producción real **no** debe pasarlas.

## Compose local (`.compose/`)

```text
postgres (postgres:16-alpine, 5432)
   └── init-scripts/01-init-schemas.sql crea administration y reporting
kafka (confluentinc/cp-kafka:7.6.0, KRaft, 9092 interno / 9094 host)
backoffice-service (build del Dockerfile, 8080)
```

- `postgres` tiene healthcheck con `pg_isready`; el servicio espera `service_healthy`.
- La URL JDBC lleva `?currentSchema=administration,reporting`.
- Kafka local es **solo un mock de desarrollo**. El cluster real, los topics y sus `.DLT` los
  provee **T11**; este contenedor existe para probar el outbox y los listeners sin la plataforma.
- `stop_grace_period: 40s`, mayor que los 30 s que el scheduler espera a un lote en curso.
- `extra_hosts: host.docker.internal:host-gateway` para salir al nginx de la plataforma.
- Credenciales `postgres/postgres` son transitorias de desarrollo.

Las variables se copian de `.compose/.env.example` a `.compose/.env` (ignorado por Git).

## Plantilla de plataforma (`.tpi/platform/`)

Es la forma "real" de correr el micro dentro de la red de la plataforma:

| Pieza | Detalle |
|---|---|
| `SERVICE_ID` / `SEGMENT` | `backoffice-service` / `backoffice` (de `tpi-integration.yml`) |
| `PORT` / `MGMT_PORT` | `8098` / `PORT + 1` (lo calcula `up.sh`) |
| Red | `tpi-backoffice` (externa, la de la plataforma) + `internal` para su base |
| Puertos | `expose`, **nunca** `ports`: solo el Gateway le habla |
| Healthcheck | `wget --spider http://127.0.0.1:$MGMT_PORT/actuator/health/readiness` |
| Scrape | labels `prometheus.scrape=true`, `prometheus.path=/actuator/prometheus`. El endpoint es anónimo (`SecurityConfig`): el scraper no manda headers del Gateway, así que sin esa regla la cadena de seguridad lo rechazaría con 401, que es la causa probable del target `down` (#386; falta confirmarla en el ambiente). Está pensado para alcanzarse por el puerto de management (`management.server.port`), que no sale por el Gateway; verificar en el despliegue que scrape y aplicación usan puertos distintos |
| Eureka | `EUREKA_INSTANCE_PREFER_IP_ADDRESS=false` para registrarse por hostname |
| Base | `<segmento>-db` en la red interna; `DB_PASSWORD` por entorno |
| Secretos | `/run/secrets/app.env` (Vault Agent, `--vault` solo en modo `mesh`) |
| Catálogo de parámetros | En `.tpi/platform` el consumidor viene activo; fuera de ahí, activar `PARAMETERS_CATALOG_CONSUMER_ENABLED=true` solo después de confirmar que los topics requeridos están provisionados por T11. Verificar que exista el grupo `tema-12-backoffice-catalog-group` |
| Shutdown | `stop_grace_period: 40s` |

`up.sh local|mesh [--vault]`:

- `local`: exige que exista la red `tpi-<segmento>` (la crea `tpi-system-compose`), apunta a
  `eureka`, `api-gateway` y `event-bus:29092` por nombre de servicio.
- `mesh`: suma `docker-compose.mesh.yml` y usa el Tailnet de la plataforma; `--vault` agrega
  `docker-compose.vault.yml` y requiere `.vault/` ya provisionado.
- Genera `.generated/db.yml` desde `db/postgres.yml` y arma la URL JDBC según el motor.

`tpi-integration.yml` es el registro que consume la skill `levantar-micro`:

```yaml
backoffice-service:
  segment: backoffice
  port: 8098
  team: grupo-06
  database: postgres
  needs:
  - llm.golden-set.manage
  - llm.institutional-calibration.manage
  - course.teaching-membership.read
  - course.parameters.read
  - accounting.account.read
  - users.directory.by-ids
  - course.cohorts.read
```

La siembra de vidas consulta por Gateway `/api/accounting/courses/{courseId}/accounts/{studentId}/lives-availability`,
audiencia `accounting-service`, scope `accounting.account.read`, timeouts de conexión/lectura de
1000/1500 ms y un intento por defecto (`T08_*` en `application.properties`). Verificar grant y
conectividad en el entorno antes de activar el flag: que el scope figure en `needs` no prueba
que ya esté concedido.

## Build y calidad

```bash
./mvnw verify              # tests + Checkstyle + PMD + JaCoCo
./mvnw package -DskipTests # jar para la imagen
```

- **Checkstyle** (`maven-checkstyle-plugin` 3.3.0) con `.code_quality/checkstyle_rules.xml`.
- **PMD** 3.26.0 con `.code_quality/pmd_rules.xml`.
- **JaCoCo** 0.8.13 con umbral **90%** (`jacoco:check` en `verify`): cobertura menor falla el
  pipeline igual que un test roto.
- Tests de integración con Testcontainers (PostgreSQL y Kafka).

## CI (GitHub Actions)

| Workflow | Dispara en | Qué hace |
|---|---|---|
| `verify.yml` | PR a `main` o `release/**` | `mvn -B verify` (tests + Checkstyle + PMD + JaCoCo) |
| `branching-name-check.yml` | PR **abierto** a `main` o `develop` | Valida el nombre de la rama y comenta el resultado |
| `build-and-push.yml` | push a `main` | `mvn package -DskipTests`, publica en GHCR (`versión`, `sha corto`, `latest`) y manda un embed a Discord |

Reglas de nombre de rama:

- A `develop`: `^(feature|fix)/[A-Za-z0-9]+.*$` (o `main`).
- A `main`: `^(release|hotfix)/[A-Za-z0-9]+.*$` (o `main`).

> `verify.yml` **no corre en PRs a `develop`**: la verificación de un PR a `develop` es manual o
> por peer review. El gate automático de calidad aplica recién cuando la rama va a `main`.

## Operación en runtime

- **Actuator** en el puerto de management: `health`, `info`, `prometheus`.
  `health.show-details=never`; probes de liveness/readiness en `/actuator/health/{liveness,readiness}`.
- **Trazabilidad**: `traceparent` (W3C) y `X-Request-Id`; el patrón de log incluye `traceId`,
  `spanId` y `requestId`. `management.tracing.sampling.probability=1.0` por defecto.
- **Access log** solo en `prod`, a stdout, con el tiempo del servidor en ms y el `X-Request-Id`
  del Gateway (sirve para separar latencia de red de latencia del servicio).
- **Hilos**: `spring.task.scheduling.pool.size=5`, uno por tarea programada (outbox, proyección,
  refresco de riesgo, limpieza de exports, evaluador de alertas).
- **Shutdown ordenado**: `spring.task.scheduling.shutdown.await-termination=true` con 30 s; el
  contenedor debe dar más margen (`stop_grace_period: 40s`).
- **Pool de conexiones**: la regla es `pool >= tareas programadas + workers de export + siembra
  de vidas + listeners + 10` (6 + 8 + 2 + 8 + 10 = 34, con `DB_POOL_MAX_SIZE=34`). El pool
  de siembra tiene 2 hilos y cola de 20 trabajos; al agregar consumidores o workers hay que
  revisar el presupuesto.
- **Vault**: `spring.config.import=optional:file:/run/secrets/app.env[.properties]` permite correr
  sin Vault en local y tomar los secretos renderizados por el Agent en la plataforma.

## Flujo Git

- Ramas `feature/<tema>` o `fix/<tema>` salen de `develop` y vuelven a `develop` por PR.
- `main` solo recibe releases (`release/**` o `hotfix/**`) y desde ahí se publica la imagen.
- Conventional Commits; sin firmas de IA ni `Co-Authored-By`.

## Limitaciones conocidas

- Con réplicas, cada tarea programada (publisher del outbox, proyección del modelo de lectura,
  evaluador de alertas y limpieza de exportaciones) corre en una sola réplica a la vez: toma una fila
  de `administration.shedlock` (V169, ShedLock). `app.scheduling.lock.enabled=false` apaga el lock
  (solo para pruebas).
- El lock no se renueva: vence a los `lockAtMostFor` aunque la réplica siga trabajando. Por eso el
  publisher del outbox (lease de 5 min) solo empieza una fila si, en su peor caso (envío al topic y a
  la DLT, `2 × (outbox.publisher.send-block-ms + outbox.publisher.send-timeout-ms)`), termina antes de
  que venza, con 30 s de margen; el resto del lote queda `PENDING` para el ciclo siguiente, en orden.
  `send-block-ms` es lo que `send()` puede esperar metadata antes de devolver el future (es el
  `max.block.ms` del productor, que se fija con ese mismo valor); sin él, con el broker caído, una fila
  podía tardar más que el lease. Si los dos valores no dejan lugar ni para una fila, el servicio no
  arranca. Un lease más largo admite lotes más grandes, pero demora que otra
  réplica tome el publisher cuando la primera se cae.
- La proyección del modelo de lectura y el refresco periódico de riesgo comparten el lock
  `readModelProjection`: nunca corren a la vez, ni en réplicas distintas. Antes de refrescar, el
  refresco se pone al día contra los checkpoints de la base (no contra la memoria de su réplica) y se
  saltea si quedan eventos por proyectar. Si una tarea encuentra el lock tomado (porque la otra está
  corriendo), ShedLock la saltea sin ejecutarla y solo lo registra en DEBUG
  (`net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor`): el refresco de riesgo, que es horario,
  puede quedar sin correr una hora cuando coincide con una proyección larga. No se pierde nada, porque
  el refresco siguiente recalcula todos los cursos; para diagnosticarlo se sube ese logger a DEBUG.
- Si un listener de Kafka lanza una excepción (por ejemplo, la base cae un momento), el mensaje se
  reentrega 3 veces con 2 s de pausa (4 entregas en total, `contratos-kafka` §8;
  `ingestion.listener.retry.max-retries` e `interval-ms`). Después va a `<topic>.DLT` y queda una
  fila `PROCESSING_ERROR` con `dead_lettered = true` en `reporting.ingestion_failure`. El header
  `x-dlt-reason` y los logs solo llevan la clase de la causa, la ruta de campos JSON y el SQLState,
  nunca el mensaje crudo (puede citar la fila o un valor del evento). Si la DLT falla, el mensaje se
  vuelve a entregar y no se registra como recuperado. Las fuentes que solo guardan algunos tipos de
  un topic compartido (T07 en `llm.events` y T05 en `challenges.events`) no se copian a la DLT, igual
  que sus registros ilegibles (`contratos-kafka` §8.1): el registro queda en `ingestion_failure` con
  `dead_lettered = false` y en el log, nunca el sobre crudo. Reintentar es seguro: los consumidores
  deduplican por `event_id`. Reprocesar lo que quedó en la DLT es manual.
- El compose local corre el perfil `prod` con Flyway permisivo; no es un compose de producción.
- Los secretos de `.compose/.env` son de desarrollo.

## Despliegue de los cambios del 24–27/10

- Aplicar V51..V56 junto con el código que las usa. V56 reconstruye el índice de alertas
  activas para excluir filas eliminadas; requiere considerar el lock según el volumen.
  Volver a código sin la restricción de borrado vuelve a mostrar esas filas.
- El catálogo viene encendido en la plantilla `.tpi/platform` (#285), pero el default de la
  aplicación sigue apagado. Comprobar valor efectivo, topics, offsets y DLT en cada entorno.
- Para el callback compartido de la GitHub App, configurar `GIT_COURSE_CALLBACK_URL` con el
  callback público de Cursos. La instalación propia se verifica por Prácticos; confirmar el
  grant `practical-challenge.github.installation.verify` en plataforma.
- `release/2.1.0` (#289) se integró en `main` el 29/10. Este relevamiento de `develop` no
  acredita publicación de imagen ni despliegue de la versión.

## Despliegue de los cambios del 28–31/10 (organizaciones)

- **Orden de migraciones.** `V150` agrega `organization_id NOT NULL` sin backfill a nueve tablas
  de reporting: una base con datos de reporting no migra sin un mapping de organización aprobado y
  un procedimiento de backfill. No se edita la migración histórica ni se inventan organizaciones.
  `V154` hace lo mismo con `manual_alert`. El smoke de la #305 cubre solo reporting vacío; ver
  [alcance y verificación](../../Revision/port-release-2.1.0-to-develop.md).
- **`V157` archiva la integración Git previa** en tablas `*_legacy` sin atribuirle un tenant. Una
  organización nace sin integración: un operador puede migrar una instalación aprobada
  explícitamente con el runbook, porque Flyway nunca atribuye filas legacy a una organización. El
  primer registro de un `installation_id` gana.
- **Rol de base.** `V153` otorga a `backoffice_rls` `SELECT` sobre
  `organization_parameter_history`. Con un rol propio (`reporting.access.rls-role`) hay que aplicar
  el grant a mano o el export `PARAMETERS_AUDIT` queda `FAILED`.
- **Permisos.** Subir `AUTHZ_MODE` de a un paso y revisar `authz.shadow.diff` antes de pasar a
  `on`. El grant efectivo de los permisos `backoffice.*` en Identity se comprueba en el entorno; el
  código no lo acredita.

## Despliegue de los cambios del 31/10–02/11

- **Migraciones nuevas: `V162`, `V164` y `V166`..`V170`.** `prod` no admite `out-of-order`, así que
  se aplican en orden y junto con el código que las usa.
- **`V164` agrega `notice_dispatch.organization_id NOT NULL`, sin default ni backfill** (#301): una
  base que ya tenga avisos manuales debe recrearse, como dice la propia migración.
- **`V166` deja el valor global de PAR-26 en `[]`** (si tenía otro valor, con una versión nueva y su
  historial) y crea las definiciones de parámetros por organización; `V167` clasifica el alcance de
  cada parámetro (#311).
- **`V169` crea `administration.shedlock`** (#302). `V168` crea `reporting.alert_breach`, con RLS, para
  la duración sostenida de las alertas (#303).
- **Ingesta encendida en `prod`.** El perfil `prod` enciende T07, T08, T10, T05 (con los tipos
  acordados) y las encuestas de T02 aunque el despliegue no pase la variable; se apagan con
  `INGESTION_T07_ENABLED=false` y sus equivalentes (tabla de variables más arriba). `V170` deja el
  contrato de T02 en `AGREED`: las cuatro métricas de encuesta del constructor existen, pero
  necesitan `INGESTION_T02_SURVEY_ENABLED` para tener datos. `V172` suma los conteos de estado académico final de
  las cohortes archivadas (`COURSE_COHORT_ARCHIVED`): las tasas de promoción y de abandono necesitan
  `INGESTION_T02_COHORT_ARCHIVED_ENABLED` y que Cursos despliegue tpi-course#292; solo hay dato de las cohortes
  archivadas después de ese despliegue.
- **Sin evidencia de despliegue.** Nada de esto acredita que las migraciones estén aplicadas ni que
  las variables tengan ese valor en un entorno: se comprueba en el historial Flyway y en la
  configuración efectiva de cada uno.
- **Pendiente en `develop`.** Al 02/11 solo queda abierta la #323 (límites del período SYS-05), que
  no agrega migraciones. La próxima versión libre es `V171`; si otra PR la reserva, recalcular
  después de cada merge.

## Despliegue de 3.1.0

### Orden de despliegue y prerrequisitos

1. **`course-service` con `platform-org/platform-service#359`:** debe estar desplegado **antes** o junto con
   Backoffice 3.1.0. Expone `GET /api/course/course-cohorts/by-organization`, requerido por el resumen
   de plataforma `ORGANIZATION_SUMMARY` (#432). Sin él, el endpoint responde `503` (y
   `REPORTING_ORGANIZATION_SUMMARY_COURSE_VERIFICATION=off` no lo mitiga en sesiones de plataforma).
2. **Permiso `course.cohorts.read`:** confirmar que `backoffice-service` tiene concedido
   `course.cohorts.read` en `platform-org/platform-service` (`registry/services.yml`).
3. **Valor por defecto de `REPORTING_T02_MEMBERSHIP_ENABLED` y secreto de servicio:** en 3.1.0 el
   default de `reporting.access.t02-membership-enabled` pasa de `false` a `true`
   (`application.properties`). Con el flag activo, `T02ClientConfig` detiene el arranque
   (`IllegalStateException`) si faltan `APP_CLIENT_ID`/`SERVICE_CLIENT_ID` o
   `APP_CLIENT_SECRET`/`SERVICE_CLIENT_SECRET`. Verificar antes de levantar la imagen que el secreto
   esté inyectado (por Vault Agent en `/run/secrets/app.env` o variable de entorno); en despliegues
   aislados sin cliente de servicio, definir explícitamente `REPORTING_T02_MEMBERSHIP_ENABLED=false`.
4. **Snapshot previo de `backoffice-db`:** tomar respaldo completo antes de iniciar la imagen 3.1.0
   (ver sección de reversión más abajo).
5. **Despliegue de `backoffice-service:3.1.0` (migraciones `V173`..`V181`):** aplica 9 migraciones
   nuevas sin modificar las previas de `main` (`V172`). No ejecutar automáticamente la reconciliación
   manual de `#421`.
6. **Coordinación con el frontend (cambios de contrato):** en 3.1.0 cambian de `List<...>` a
   `PageDto<...>` las respuestas de `GET /api/backoffice/llm/models`, `/llm/providers`,
   `/llm/provider-credentials` y `/llm/golden-set/runs`, y `PARAMETERS_AUDIT` pasa de 6 columnas
   (historial de parámetros en `v3.0.0`) a 8 columnas desde `administration.audit_entry`. Desplegar
   el frontend compatible con `PageDto` coordinadamente con Backoffice 3.1.0 (un frontend de 3.0.0
   esperaría un arreglo en las pantallas administrativas de LLM). Se mantiene versión menor (`3.1.0`)
   porque backend y frontend se despliegan de manera coordinada dentro de la plataforma del TPI y no
   como API pública con consumidores externos versionados.
7. **Verificación post-despliegue y cierre GitFlow:** ejecutar el smoke test del PDF
   `ORGANIZATION_SUMMARY` en vivo con `enforce` activo, crear el tag `v3.1.0` sobre `main` y realizar
   el back-merge de `main` hacia `develop`.

### Migraciones `V173`..`V181` y volumen ensayado

- En el TPI no existe una base productiva separada de mayor volumen; el entorno vivo compartido es
  `backoffice-db`, donde `V173`..`V181` se ejecutaron con `success = true` en **892 ms totales**
  (`V180`: **281 ms** sobre 1.432 eventos de `courses.events` y 501 filas en `audit_entry`).
- **Advertencia sobre `V180` en volúmenes grandes:** `V180` recorre `reporting.ingested_event` dentro
  de la transacción de Flyway usando un bloque `BEGIN ... EXCEPTION` por fila (una subtransacción por
  fila). Si se aplicara sobre una base mucho más grande con réplicas concurrentes en despliegue
  rodante, superar 64 subtransacciones activas puede desbordar la caché de `PGPROC` y degradar
  snapshots concurrentes; en ese escenario se recomienda aplicar la migración en ventana controlada
  sin réplicas viejas atendiendo en paralelo.

### Plan de recuperación y límites de reversión (rollback)

Una vez aplicadas `V173`..`V181`, **no es seguro volver únicamente la imagen a `3.0.0` manteniendo la
base migrada**:
- `3.0.0` no reconoce el nuevo valor de enum `ORGANIZATION_SUMMARY` en `reporting.export_job`
  (`V176`) al leer filas persistidas.
- `3.0.0` carece del `@SQLRestriction` sobre `invalidated_at` en `CourseOrganization` (`V181`), por lo
  que trataría cohortes invalidadas como válidas.
- `3.0.0` no escribe en `administration.audit_entry` (`V178`..`V180`) e ignora la baja lógica
  `deleted_at` de alertas manuales (`V175`).

Por lo tanto, el plan de recuperación ante un fallo crítico tras actualizar a `3.1.0` consiste en
detener `backoffice-service`, **restaurar el snapshot previo de `backoffice-db`** tomado en el paso 4
y volver a levantar la imagen `3.0.0`.

## Despliegue de 3.2.0

Release de `develop` a `main` con los cambios del 21 al 23/11. **No hay migraciones nuevas** (la última
sigue siendo `V181`), no hay variables de entorno obligatorias nuevas y los cambios de contrato son
aditivos: un frontend que no use lo nuevo sigue funcionando igual.

### Qué cambia

- **Catálogo de parámetros (#439):** `GET /api/backoffice/parameters` con `page` o `size` acepta `type`
  (`COURSE` o `SYSTEM`), `status`, `q` y `sort`. Hasta 3.1.0 ignoraba `type`, así que las pestañas Cursos
  y Sistema del front mostraban todos los parámetros juntos. Un valor fuera de contrato responde `400`;
  sin `page` ni `size` el arreglo completo sigue igual e ignora los filtros.
- **KPIs CSAT (#440, #443):** `POST /api/backoffice/reports/platform/courses/query` devuelve una página de
  cursos filtrada y ordenada, y `GET /api/backoffice/reports/platform/kpis` solo el consolidado.
  `GET /api/backoffice/reports/platform` no cambia.
- **Reportes dinámicos (#441):** `POST /api/backoffice/reports/run` acepta `sort`, `order`, `include`,
  `include_any`, `exclude` y `ranges`, y responde `unfiltered_elements`. Sin los campos nuevos todo sigue
  igual.
- **Tutor de IA (#434):** la métrica deja de ofrecerse en el catálogo de métricas; el valor del enum se
  conserva para no romper lo guardado.
- **Entregas tardías (#436):** el alcance del token de servicio hacia Prácticos pasa a
  `practical-challenge.course-attempt-summaries.read` (`T05_SUMMARY_SCOPE`). Con
  `REPORTING_PRACTICE_SYNC_ENABLED=false`, que es el valor por defecto, no tiene efecto.
- **Auditoría de credenciales de IA (#437):** proyecta en `administration.audit_entry` los seis eventos
  `PROVIDER_CREDENTIAL_*` que T07 publica en `llm.events`. La bandera
  `AUDIT_LLM_CREDENTIAL_EVENTS_ENABLED` vale `true` por defecto y requiere `INGESTION_T07_ENABLED=true`;
  apagada, los eventos se descartan sin recuperación. No hay migraciones. Los eventos llegan cuando T07
  habilita `LLM_CREDENTIALS_AUDIT_EVENTS_ENABLED=true`.
- **Calidad (#448):** limpieza de código muerto y duplicado (métodos de repositorio sin uso y constantes
  de roles centralizadas en `LegacyRoles`). No cambia contratos HTTP ni Kafka, y no hay migraciones.
- **Pruebas y documentación (#442, #447):** dos pruebas inestables del gate y la documentación de los
  endpoints de KPIs paginados.

### Orden de despliegue

1. **Merge de `release/3.2.0` a `main`:** el workflow publica la imagen con las etiquetas `3.2.0`, el SHA
   corto y `latest`. La etiqueta `3.1.0` no se pisa porque la versión subió.
2. **Recrear `backoffice-service` con la imagen `3.2.0`:** publicar la imagen no despliega por sí solo.
   No hay prerrequisitos en otros servicios ni snapshot obligatorio, porque no hay migraciones.
3. **Verificación posterior:** en Parámetros, la pestaña Cursos lista solo los de curso y la pestaña
   Sistema solo los de sistema; el tablero de KPIs carga sin errores.
4. **Cierre GitFlow:** crear el tag `v3.2.0` sobre `main` y hacer el back-merge de `main` hacia `develop`.

### Reversión

Como no hay migraciones desde 3.1.0, volver la imagen a `3.1.0` es compatible con la base actual y no
exige restaurar ningún snapshot. Se pierden los filtros del catálogo, los endpoints de KPIs paginados y los
campos nuevos de `/reports/run`, y deja de proyectarse la auditoría de
credenciales de IA. Las filas que ya se hayan guardado en `audit_entry` quedan en la base y `3.1.0` las muestra
con el código del evento hecho legible.
