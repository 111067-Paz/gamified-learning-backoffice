# SKILL — Despliegue y configuración por ambiente

> Detalle completo en `docs/backend/docs/09-despliegue.md`.

## Modos de ejecución

| Modo | Comando | Perfil | Para qué |
|---|---|---|---|
| IDE | `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` | `dev` | Desarrollo diario |
| Infra local | `docker compose -f .compose/docker-compose.yml up -d` | `prod` | Probar el jar en contenedor |
| Plataforma | `cd .tpi/platform && ./up.sh local` (o `mesh`) | `prod` | Integración con Gateway/Eureka/Kafka reales |

## Infraestructura local

```bash
docker compose -f .compose/docker-compose.yml up -d postgres kafka
docker compose -f .compose/docker-compose.yml up -d --build   # incluida la app
```

- `postgres:16-alpine` en `5432`, crea los esquemas `administration` y `reporting`.
- `cp-kafka:7.6.0` en modo KRaft: `kafka:9092` interno, `localhost:9094` para el host.
  **Es un mock de desarrollo**: el cluster real y los topics son de T11.
- `backoffice-service` en `8080`, con `SPRING_PROFILES_ACTIVE=prod` y `stop_grace_period: 40s`.
- Copiá `.compose/.env.example` a `.compose/.env` (no se commitea).

## Migraciones (Flyway)

- Archivos en `src/main/resources/db/migration/`, `V<n>__descripcion.sql`.
- **Nunca modifiques una migración ya aplicada**: creá una nueva.
- `ddl-auto=validate`: Hibernate valida, Flyway crea.
- `dev` permite `out-of-order` y `baseline-on-migrate`; `prod` los prohíbe (historia única).
- Si sembrás un parámetro, agregá su fila en `global_parameter_history` **en la misma migración**.
- Ver `SKILL-migracion-flyway.md`.

## Configuración

- `application.properties`: valores comunes y placeholders.
- `application-dev.properties`: Postgres local, SQL visible, Eureka apagado, Flyway permisivo.
- `application-prod.properties`: sin defaults para datasource/Kafka, Flyway estricto, access log.
- Secretos: variables de entorno o `/run/secrets/app.env` (Vault Agent). **Nunca** en el repo.
- En `prod` el arranque falla si falta datasource, Kafka, `GATEWAY_URL` o `GATEWAY_SHARED_SECRET`
  (esta última puede estar vacía).

## Correr en la plataforma

```bash
cd .tpi/platform
cp .env.example .env    # SERVICE_ID, SEGMENT, PORT, DATABASE, DB_PASSWORD...
./up.sh local           # o ./up.sh mesh --vault
```

- `tpi-integration.yml` define segmento, puerto (`8098`) y scopes que necesita el micro.
- El micro **no publica puertos**: solo `expose`, porque únicamente el Gateway le habla.
- Management en `PORT + 1`; el healthcheck pega en `/actuator/health/readiness`.
- Los labels `prometheus.*` habilitan el scrape de `/actuator/prometheus`.

## Imagen

```bash
./mvnw package -DskipTests
docker build -t backoffice-service .
```

- `Dockerfile` de una etapa sobre `distroless/java21-debian12:nonroot`.
- El jar se construye antes; la imagen no compila.
- No hay shell en la imagen: para depurar, mirá logs y actuator.

## Verificación rápida

```bash
curl http://localhost:8081/actuator/health
curl http://localhost:8081/actuator/prometheus | head
curl http://localhost:8080/swagger-ui.html
```

En la plataforma, el healthcheck del compose ya valida readiness; si el contenedor queda
`unhealthy`, mirá los logs (`docker logs backoffice-service`).

## Errores comunes

| Síntoma | Causa |
|---|---|
| `Profile prod cannot start: required ...` | Falta una variable obligatoria de `prod` |
| `Detected resolved migration not applied` | Migración nueva con versión menor en `prod` |
| El healthcheck nunca pasa | Flyway/Hibernate falló al arrancar; revisá el log |
| El contenedor se reinicia en loop | Falta `SPRING_KAFKA_BOOTSTRAP_SERVERS` o la DB no resuelve |
| `403` en todas las llamadas | Faltan headers del Gateway o el rol no está en la lista |
