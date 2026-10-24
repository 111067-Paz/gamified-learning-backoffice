# SKILL — Build, tests y ejecución local

## Prerrequisitos

- **JDK 21**
- **Maven** (o el wrapper incluido: `./mvnw` / `mvnw.cmd`)
- **Docker** para los tests de integración con Testcontainers y para el compose local

## Compilar

```bash
./mvnw clean compile      # compila src/main
./mvnw clean package      # jar ejecutable en target/
```

No hay módulos: no uses `-pl` ni `-am`. El único POM es la raíz.

## Correr los checks

```bash
./mvnw test     # solo tests
./mvnw verify   # tests + Checkstyle + PMD + JaCoCo (lo mismo que el CI)
```

`verify` es el comando que importa: si falla Checkstyle, PMD o la cobertura (< 90%), el PR no
debería mergearse aunque los tests pasen.

- **Checkstyle:** `.code_quality/checkstyle_rules.xml`
- **PMD:** `.code_quality/pmd_rules.xml`
- **JaCoCo:** `jacoco:check` en la fase `verify`

## Escribir tests

- **Unitario:** `@ExtendWith(MockitoExtension.class)` + `@Mock` / `@InjectMocks`. Nada de
  `@SpringBootTest` para lógica pura.
- **Integración:** `@SpringBootTest` + Testcontainers. Usá
  `@Testcontainers(disabledWithoutDocker = true)` para que el test se saltee limpio si no hay Docker.
- **Boot 4:** `@MockBean` no existe. Usá `@MockitoBean` o `@MockitoSpyBean` de
  `org.springframework.test.context.bean.override.mockito`.
- Estructura AAA con `// GIVEN`, `// WHEN`, `// THEN` y nombres
  `metodo_escenario_resultado`.
- Probar límites, nulos, negativos y caminos de excepción, no solo el happy path.
- Todo mapper de ModelMapper lleva un test campo por campo.

## Levantar la infraestructura local

```bash
# desde la raíz del repo
docker compose -f .compose/docker-compose.yml up -d postgres kafka
```

Eso deja Postgres en `localhost:5432` y Kafka en `localhost:9094` (listener host). Los esquemas
`administration` y `reporting` los crea `01-init-schemas.sql`; las tablas, Flyway al arrancar.

Para levantar todo (incluida la app en contenedor):

```bash
docker compose -f .compose/docker-compose.yml up -d --build
```

## Ejecutar la aplicación

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

- API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Actuator (otro puerto): `http://localhost:8081/actuator/health`
- Eureka apagado en `dev` salvo `EUREKA_ENABLED=true`.

Variables mínimas para `dev`: el perfil ya trae defaults de Postgres y Kafka. Si querés otro
broker, `SPRING_KAFKA_BOOTSTRAP_SERVERS`.

## Problemas típicos

| Síntoma | Causa probable |
|---|---|
| `Detected resolved migration not applied` | Perfil `prod` con una migración nueva de versión menor; en `dev` `out-of-order` está permitido |
| `Schema-validation: missing table` | Flyway no corrió o el `ddl-auto` no es `validate` |
| Los tests de integración no arrancan | Docker apagado; usar `disabledWithoutDocker` |
| `401` en llamadas locales | Faltan los headers del Gateway (`X-User-Id`, `X-User-Roles`); Swagger no los inyecta solo |
| El contenedor muere al apagar | `stop_grace_period` menor que los 30 s del scheduler |

## Regla de oro

No commitees con `-DskipTests` “para ver si compila”. El gate real es `./mvnw verify`.
