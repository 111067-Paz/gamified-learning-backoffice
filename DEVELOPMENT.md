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

**Qué incluye el entorno completo (I0b):**
- Contenedor de **PostgreSQL** con dos esquemas lógicos inicializados (`administration` y `reporting`).
- Broker de **Apache Kafka** (modo KRaft) para eventos asíncronos y Transactional Outbox.
- Contenedor de la **App**, conectado por red interna (`backoffice-network`).
- Conexión configurable hacia Eureka Server (`EUREKA_URL`).

**Accesos previstos del entorno completo:**
- **App:** [http://localhost:8080](http://localhost:8080)
- **Swagger UI:** [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- **Healthcheck:** [http://localhost:8080/ping](http://localhost:8080/ping)
- **PostgreSQL externo (desde host):** `localhost:5432`
- **Kafka broker externo (host):** `localhost:9092`

**Verificar esquemas y tablas una vez levantado:**

```sql
-- Ver los esquemas creados
\dn

-- Ver tablas del esquema administration
\dt administration.*

-- Ver tablas del esquema reporting
\dt reporting.*
```

---

## 🔧 Configuración de perfiles

| Perfil | Base de datos | Mensajería | Uso |
|---|---|---|---|
| `dev` | H2 en memoria (`ddl-auto=create-drop`) | Mocks / Local | Desarrollo rápido sin dependencias |
| `prod` | PostgreSQL (`administration` / `reporting`) | Apache Kafka real | Entorno Docker y despliegue real |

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
