#  TPI Backoffice (Tema 12) — Guía de Desarrollo

Este documento explica cómo levantar y trabajar con el microservicio **Backoffice** (Grupo 2W2-G06).  
El microservicio administra la configuración global de la plataforma, la gobernanza de modelos y la consolidación de analítica/reportes.

---

## 🏛️ Contrato de Nombres (según `idea.md` / Tema 01)

Siguiendo la convención oficial de arquitectura de cátedra y del API Gateway (Tema 01):

| Componente | Convención oficial (`idea.md`) | Valor en nuestro microservicio |
|---|---|---|
| **Nombre del Repositorio** | `tpi-{nombre}` | `tpi-backoffice` |
| **Nombre Eureka (`spring.application.name`)** | `{nombre}-service` | `backoffice-service` |
| **Prefijo de ruteo externo en Gateway** | `/api/{nombre}/**` | `/api/backoffice/**` (y `/api/administration/**`, `/api/reports/**`) |

---

## ⚙️ Delimitación de Parámetros Globales (PAR-01..24)

El catálogo global de la plataforma comprende hasta 24 parámetros, pero **el Backoffice NO gestiona todos**. De acuerdo con el plan canónico (`plan/PARAMETROS.md` y `tareas-sprint1.md`):

### ❌ Parámetros EXTERNOS (NO pertenecen a Backoffice)
Los siguientes parámetros fueron descartados de nuestro dominio y **NO deben existir en nuestro seed de base de datos**:
- **`PAR-03`** (Monedas por desafío obligatorio/opcional): **EXTERNO** gestionado por **Tema 09 (Mercado)**.
- **`PAR-06`** (Precio de una vida): **EXTERNO** gestionado por **Tema 09 (Mercado)**.
- **`PAR-07`** (Precio de equipamiento): **EXTERNO** gestionado por **Tema 09 (Mercado)**.
- **`PAR-12`** (Vidas iniciales y máximo): **EXTERNO** gestionado por **Tema 08 (Banco)**.
- **`PAR-24`** (`session_inactivity_timeout_minutes`): **EXTERNO** gestionado por **Tema 01 (Usuarios)**.

### ✅ Parámetros gestionados por Backoffice
- **Confirmados (PRD):** `PAR-01`, `PAR-02`, `PAR-04`, `PAR-05`, `PAR-08`, `PAR-09`, `PAR-10`, `PAR-11`, `PAR-13`, `PAR-14`, `PAR-15`, `PAR-16`, `PAR-17`, `PAR-18`.
- **Candidatos deducidos (a validar):** `PAR-19` (penalidad tardía), `PAR-20` (ventana de gracia), `PAR-22` (límite desafíos IA), `PAR-23` (frescura reporting), `PAR-25` (vencimiento de intento). *(PAR-21 suspendido)*.
- **Regla estricta:** En la tarea US-01 T1 (Team Member 05), el seed `V2__global_parameter.sql` se inicializa **sin** PAR-03, 06, 07 ni 12.

---

## 🔄 Escenarios de desarrollo

Usamos dos escenarios principales de desarrollo:
- 💻 **Desarrollo rápido** (H2 en memoria, sin Docker)
- 🐳 **Entorno completo con Docker** (App + PostgreSQL multi-esquema + Apache Kafka)

---

### 1️⃣ Desarrollo rápido con H2 (sin Docker)

```bash
# Windows
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"

# Linux / macOS
./mvnw spring-boot:run "-Dspring-boot.run.profiles=dev"
```

**Qué pasa:**
- Arranca el microservicio localmente en tu máquina (Java 21 + Spring Boot 4.0.0).
- Utiliza la base de datos **H2 en memoria**.
- Las tablas se crean al inicio y se limpian al detener la aplicación (`ddl-auto=create-drop`).
- Eureka Discovery Client permanece inactivo en perfil `dev` para evitar ruido de conexión.

**Accesos en modo rápido:**
- **App:** [http://localhost:8080](http://localhost:8080)
- **Swagger UI:** [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- **Healthcheck / Ping:** [http://localhost:8080/ping](http://localhost:8080/ping) o [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)
- **Consola H2:** [http://localhost:8080/h2-console](http://localhost:8080/h2-console)
  - JDBC URL: `jdbc:h2:mem:testdb`
  - Usuario: `sa`
  - Contraseña: *(vacío)*

**Cuándo usar:**
- Desarrollo rápido de lógica de negocio y endpoints.
- Pruebas unitarias de controladores, mappers y servicios.
- Iteración ligera sin requerir infraestructura externa.

---

### 2️⃣ Entorno completo con Docker (App + PostgreSQL + Kafka)

> ⚠️ *Infraestructura a implementar en la tarea **I0b** (`.compose/docker-compose.yml`).*

```bash
docker compose -f .compose/docker-compose.yml up -d --build
```

**Qué pasa:**
- Levanta el contenedor de **PostgreSQL 16** con los esquemas lógicos `administration` y `reporting` inicializados.
- Levanta el broker de **Apache Kafka 7.6.0** (modo KRaft) para eventos asíncronos y Transactional Outbox.
- Compila y levanta el microservicio **backoffice-service** como contenedor separado.
- Todos los componentes se comunican por la red interna `backoffice-network`.
- La app arranca con el perfil `prod` conectándose a Postgres y Kafka.

> [!NOTE]
> **Credenciales de desarrollo:** Se mantienen contraseñas y valores por defecto (`postgres/postgres`) de forma temporal para facilitar el desarrollo local e integración del equipo. Se reemplazarán por variables de entorno seguras una vez definidos los secretos de producción.

> [!WARNING]
> **Kafka es un servicio externo (a modo de prueba local):**
> La infraestructura central de Apache Kafka, el catálogo de topics y la convención de eventos son administrados por el microservicio externo de **Tema 11 (Social y Notificaciones)**.  
> El broker de Kafka incluido en este compose es **estrictamente a modo de prueba local** (simulador auxiliar) para permitir el testeo desconectado del Transactional Outbox (US-02) y de los consumidores.  
> **Para probar Kafka como corresponde en un entorno integrado real**, se debe hablar y coordinar la actualización de datos, esquemas de eventos y topics directamente con el equipo responsable de Kafka (Tema 11).

**Accesos:**
- **App:** [http://localhost:8080](http://localhost:8080)
- **Swagger UI:** [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- **Healthcheck / Ping:** [http://localhost:8080/ping](http://localhost:8080/ping)
- **PostgreSQL externo (desde host):** `localhost:5432`
- **PostgreSQL interno (desde contenedor):** `postgres:5432`
- **Kafka broker interno (desde contenedor):** `kafka:9092`
- **Kafka broker externo (desde host / IDE):** `localhost:9094`

**Conexión manual a PostgreSQL dentro del contenedor:**

```bash
docker exec -it backoffice-postgres psql -U postgres -d backoffice_db
```

**Conexión desde tu host (DBeaver / DataGrip / pgAdmin / CLI):**
- **Host:** `localhost`
- **Port:** `5432`
- **User:** `postgres`
- **Password:** `postgres`
- **Database:** `backoffice_db`

**Verificar esquemas y tablas una vez levantado (en `psql`):**

```sql
-- Ver los esquemas creados
\dn

-- Ver tablas del esquema administration
\dt administration.*

-- Ver tablas del esquema reporting
\dt reporting.*
```

**Cuándo usar:**
- Testing completo de integración del sistema.
- Validación de persistencia real y migraciones Flyway.
- Pruebas del ciclo Transactional Outbox hacia Kafka y Consumers.
- Demos o despliegues en un entorno reproducible e idéntico a producción.

---

## 🛠️ Comandos útiles

**Ver contenedores activos:**

```bash
docker ps
```

**Ver logs de la aplicación:**

```bash
docker compose -f .compose/docker-compose.yml logs -f backoffice-service
```

**Ver logs de PostgreSQL:**

```bash
docker compose -f .compose/docker-compose.yml logs -f postgres
```

**Ver logs de Apache Kafka:**

```bash
docker compose -f .compose/docker-compose.yml logs -f kafka
```

**Detener todo el entorno:**

```bash
docker compose -f .compose/docker-compose.yml down
```

**Reconstruir desde cero (incluye recreación limpia de base de datos y volúmenes):**

```bash
docker compose -f .compose/docker-compose.yml down -v
docker compose -f .compose/docker-compose.yml up -d --build
```

---

## 🔧 Configuración de perfiles

| Perfil | Base de datos | Mensajería | Uso |
|---|---|---|---|
| `dev` | H2 en memoria (`ddl-auto=create-drop`) | Mocks / Local | Desarrollo rápido sin dependencias |
| `prod` | PostgreSQL (`administration` / `reporting`) | Apache Kafka real | Entorno Docker y despliegue real |

---

## 🔒 Seguridad por fila de los reportes (RLS, V20)

Las tablas de `reporting` con `course_id` (`cohort_roster`, `student_activity_summary` y las que se agreguen) tienen Row Level Security con `FORCE`: cada transacción de un reporte solo ve el curso que le asigna `ReportScopeResolver` (o todos, para ADMIN). Sin ese contexto no se ve ninguna fila.

**Requisito del usuario de PostgreSQL de la aplicación.** Un superusuario (por ejemplo `postgres`, el del compose) **ignora RLS aunque haya `FORCE`**. Por eso las lecturas de reportes cambian, dentro de su transacción, al rol `backoffice_rls` (sin `BYPASSRLS`, solo `SELECT` sobre `reporting`) con `set_config('role', 'backoffice_rls', true)`. Para eso el usuario de la aplicación tiene que **tener ese rol concedido**:

| Usuario con el que conecta la app | Qué hace V20 | Qué hay que configurar |
|---|---|---|
| Superusuario, o con `CREATEROLE` (caso del compose) | Crea `backoffice_rls` y lo concede al usuario que migra (`GRANT backoffice_rls TO current_user`) | Nada |
| Dueño de las tablas **sin** `CREATEROLE` | No puede crear el rol: deja un `WARNING` en el log de Flyway y sigue | Opción A: que un administrador de la base ejecute `CREATE ROLE backoffice_rls NOLOGIN NOSUPERUSER NOBYPASSRLS;` y `GRANT backoffice_rls TO <usuario_app>;` (más los `GRANT SELECT` de V20). Opción B: correr con `REPORTING_RLS_ROLE=` (vacío): no se cambia de rol y `FORCE` aplica igual al dueño |
| Usuario que migra distinto del que usa la app | Concede el rol solo al que migra | `GRANT backoffice_rls TO <usuario_app>;` |

Si el rol está configurado pero el usuario no lo tiene concedido, cada reporte falla con `permission denied to set role "backoffice_rls"`. Para verificarlo: `SELECT pg_has_role(current_user, 'backoffice_rls', 'MEMBER');` conectado con el usuario de la app.

Propiedades: `reporting.access.rls-enabled` (`REPORTING_RLS_ENABLED`, encendida; en los tests con H2 está apagada), `reporting.access.rls-role` (`REPORTING_RLS_ROLE`, por defecto `backoffice_rls`) y `reporting.access.t02-membership-enabled` (`REPORTING_T02_MEMBERSHIP_ENABLED`, apagada hasta que cierre el contrato C3 con T02).

---

## 🔄 Reproceso de Read Models (Proyector HU10/HU11)

El proyector de actividad de estudiantes (`ReadModelProjectorImpl`) opera de forma **estrictamente incremental**: acumula contadores (`attempts += 1`, `passed += 1`) a medida que consume eventos de `challenge_completed` y `challenge_failed` a partir de un cursor de avance (`reporting.projection_checkpoint`).

El proyector **no** almacena una bitácora granular de IDs de eventos procesados en la tabla de resumen (`reporting.student_activity_summary`). Por este motivo, si se reinicia o rebobina el cursor de checkpoint a `0` sin limpiar previamente la tabla de resumen, los eventos re-leídos **duplicarán los contadores** (comportamiento validado en `ReadModelProjectorReprocessingTest`).

### Procedimiento operativo obligatorio para Replay / Reproceso completo:
Para regenerar de forma segura el read model desde el origen de eventos:
1. **Detener la ingesta/proyector:** Pausar o suspender temporalmente la ejecución del scheduler o consumidor del proyector.
2. **Limpiar el Read Model:** Ejecutar `TRUNCATE TABLE reporting.student_activity_summary;` para eliminar las agregaciones previas.
3. **Reiniciar el Checkpoint:** Actualizar `reporting.projection_checkpoint` para la proyección deseada (ej. `CHALLENGE_ACTIVITY`) reseteando `last_event_row_id = 0` y `last_received_at = '1970-01-01 00:00:00+00'`.
4. **Reanudar la ejecución:** Reactivar el servicio proyector para procesar secuencialmente el histórico de eventos desde el principio sin duplicación.

---

## 🌿 Flujo de ramas (GitFlow obligatorio)

```
feature/<algo> o fix/<algo>  (desde develop)
      │ PR con ≥1 review
      ▼
   develop   ← integración del sprint
      │ (release)
      ▼
release/* / hotfix/*  →  main
```

- Todo trabajo se realiza en ramas `feature/*` o `fix/*` que parten de `develop` y abren PR hacia `develop`.
- Commits bajo estándar de **Conventional Commits** (`feat:`, `fix:`, `chore:`, etc.), sin atribución de co-autoría AI.
- Prohibido el push directo a ramas protegidas.

---

## 🛡️ Controles de Calidad y Verificación

Antes de enviar un Pull Request o solicitar revisión:

```bash
# Correr tests unitarios
.\mvnw.cmd test

# Verificación completa (incluye PMD, Checkstyle y JaCoCo >= 90%)
.\mvnw.cmd verify

# Linter y análisis estático individual
.\mvnw.cmd pmd:check
.\mvnw.cmd checkstyle:check
```

---

## 🚀 Inicio rápido para nuevos desarrolladores

**Requisitos:**
- Docker Desktop
- Java 21
- Maven 3.9+ (o usar los wrappers `./mvnw` / `.\mvnw.cmd`)

**Primeros pasos:**

```bash
# 1. Clonar el repositorio
git clone <url-repo>
cd tpi-backoffice

# 2. Opción A – Desarrollo rápido (H2 en memoria, sin Docker)
# Windows
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
# Linux / macOS
./mvnw spring-boot:run "-Dspring-boot.run.profiles=dev"

# 2. Opción B – Todo en Docker (App + PostgreSQL multi-esquema + Kafka KRaft)
docker compose -f .compose/docker-compose.yml up -d --build
```

---

## 🐛 Troubleshooting

**Puerto 5432 ocupado (PostgreSQL local en el host):**

Si ya tenés un servicio de PostgreSQL corriendo en tu máquina física:

```bash
# Windows
netstat -ano | findstr :5432
taskkill /PID <PID> /F

# Linux / macOS
sudo lsof -ti:5432 | xargs kill -9
```
*Alternativa recomendada:* Configurar `POSTGRES_PORT=5433` en `.compose/.env` para mapear a otro puerto en el host sin cerrar tu base de datos local.

**Puerto 8080 ocupado (App):**

```bash
# Windows
netstat -ano | findstr :8080
taskkill /PID <PID> /F

# Linux / macOS
sudo lsof -ti:8080 | xargs kill -9
```
*Alternativa recomendada:* Configurar `BACKOFFICE_PORT=8081` en `.compose/.env`.

**Puerto 9092 o 9094 ocupado (Kafka):**

```bash
# Windows
netstat -ano | findstr :9092
# Linux / macOS
sudo lsof -ti:9092 | xargs kill -9
```

**Errores de conexión a PostgreSQL:**

```bash
# 1. Verificar estado y healthcheck de los contenedores
docker ps

# 2. Revisar logs del contenedor postgres
docker compose -f .compose/docker-compose.yml logs postgres

# 3. Probar conexión manual con psql dentro del contenedor
docker exec -it backoffice-postgres psql -U postgres -d backoffice_db
```

