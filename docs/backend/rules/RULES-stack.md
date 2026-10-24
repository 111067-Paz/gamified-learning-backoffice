# RULES — Stack y convenciones de código

## Stack (obligatorio)

- **Java 21 (LTS)** + **Spring Boot 4.0.0** + **Maven**, en un **mono-módulo** (`tpi-backoffice`).
- Persistencia con **JPA/Hibernate** (Spring Data JPA) sobre **PostgreSQL 16**, **1 datasource** y
  **2 esquemas lógicos**: `administration` y `reporting`.
- Mensajería con **Kafka** (Spring for Apache Kafka). **No** agregues otro broker.
- Migraciones con **Flyway** (`src/main/resources/db/migration`).
- API docs con **springdoc/OpenAPI 3** (`/swagger-ui.html`).
- Pruebas: **JUnit 5 + Mockito**; integración con **Testcontainers** (PostgreSQL y Kafka).
- Calidad: **Checkstyle**, **PMD** y **JaCoCo con umbral 90%**, todo dentro de `mvn verify`.

**No existe** en este repo: POM padre con módulos, gateway propio, Eureka propio, Config Server,
database-per-service ni un servicio por esquema. El gateway, Eureka y Kafka son de otros temas.

## Paquete base y estructura

Todo el código vive bajo `ar.edu.utn.frc.tup.p4`:

```text
ar.edu.utn.frc.tup.p4
├── administration/   ← esquema administration (parámetros, settings, auditoría, LLM, git)
├── reporting/        ← esquema reporting (ingesta, read model, reportes, alertas, exports)
├── common/           ← DTOs transversales, error codes, cliente de token, interceptores
├── configs/          ← seguridad, Kafka, mappers, OpenAPI, scheduling, properties
└── controllers/      ← endpoints transversales (ping) y GlobalExceptionHandler
```

Cada bounded context repite la misma estructura:

```text
<contexto>/
├── controllers/   ← controllers delgados (algunos con subcarpetas por área)
├── services/      ← interfaces de casos de uso
│   └── impl/      ← implementaciones
├── repositories/  ← Spring Data JPA
├── entities/      ← entidades JPA
├── dtos/          ← DTOs de request/response y de eventos
├── mappers/       ← mappers inyectables
├── consumers/     ← listeners de Kafka (solo donde aplica)
├── configs/       ← @ConfigurationProperties del contexto
└── exceptions/    ← excepciones propias del contexto
```

## Capas

- Flujo: `controller → service (interface) → service impl → repository / cliente externo`.
- **Prohibido:** reglas de negocio en controllers; acceso a repositorios desde controllers;
  dependencias de Spring MVC en la lógica de cálculo puro.
- Los controllers reciben DTOs, validan con `@Valid`, delegan y devuelven DTOs. **Nunca** exponen
  entidades JPA.
- Las excepciones de negocio extienden `BackofficeException` y llevan un `BackofficeErrorCode`.

## Convenciones de código

- **Prohibido `var`**: tipos explícitos siempre.
- **Prohibido `@Autowired`** en producción: constructor + `private final` +
  `@RequiredArgsConstructor`.
- **Prohibido `@Data` en entidades JPA**: usar `@Getter`, `@Setter`, `@NoArgsConstructor` (y
  `@AllArgsConstructor` si hace falta). Forzar `LAZY` en `@ManyToOne`/`@OneToOne`.
- **Prohibido FQCN** en el cuerpo del código: siempre `import`.
- **Un solo `@Bean ModelMapper`** en `configs/MappersConfig`; nunca `new ModelMapper()` dentro de un
  service.
- Colecciones por interfaz (`List`, `Set`, `Map`); nunca devolver `null`, devolver `List.of()`.
- Dinero con `BigDecimal` (BD `DECIMAL(19,2)`/`NUMERIC`) y `compareTo()`.
- Fechas en **UTC**; `OffsetDateTime`/`Instant` en el cable.
- **Open Session in View apagado** (`open-in-view: false`); `ddl-auto=validate` en todos los
  perfiles serios (Flyway es el único que crea esquema).
- `@Transactional` solo donde hace falta. El outbox y la auditoría exigen
  `Propagation.MANDATORY` y transacción de escritura (no read-only).
- **Comentarios, Javadoc y `@DisplayName` en inglés.** Los mensajes técnicos de excepción también.
  Los datos de dominio que ve el usuario (por ejemplo el `recommended_action` de un evento)
  pueden ir en español. Los mensajes de commit van en español.
- No agregues comentarios que repitan el código; solo el "por qué".

## Nombres en el cable (`snake_case`)

- Los cuerpos HTTP y los eventos Kafka viajan en **`snake_case`**; el código Java sigue en
  `camelCase`.
- Cada campo de más de una palabra declara `@JsonProperty("snake_case")`, **campo por campo**.
- **Prohibida** la estrategia global (`spring.jackson.property-naming-strategy`) y `@JsonNaming`:
  el mismo `ObjectMapper` serializa el outbox, la ingesta y el JSON guardado en la base.
- Si un DTO se persiste o se comparte con otro micro, el nombre viejo se sigue leyendo con
  `@JsonAlias` y un test que lo cubra.
- El guardián `SnakeCaseContractTest` verifica DTOs HTTP y de Kafka.
- No cambian: valores de enums, headers, path/query params, claves de MDC/logs ni las claves de
  los valores de parámetros (salvo la excepción documentada de PAR-12 desde V31).

## Tests (Spring Boot 4)

- Estructura AAA con `// GIVEN`, `// WHEN`, `// THEN`.
- Nombre: `metodoEvaluado_escenarioDeEntrada_resultadoEsperado`.
- Unitarios: `@ExtendWith(MockitoExtension.class)` + `@Mock`/`@InjectMocks`. Prohibido
  `@SpringBootTest` para lógica pura.
- **`@MockBean` fue eliminado en Boot 4**: usar `@MockitoBean` (colaborador) o
  `@MockitoSpyBean` (el bean bajo prueba), de
  `org.springframework.test.context.bean.override.mockito`.
- Integración: `@SpringBootTest` + Testcontainers. No mockees Postgres ni Kafka si el caso es de
  integración.
- Todo mapper con ModelMapper lleva un test que verifica campo por campo.
- Cobertura **≥ 90%** global; `jacoco:check` corre en `verify` y rompe el pipeline.

## Documentación

- Si cambiás un endpoint, un evento, una tabla o una regla, actualizá `docs/backend/`.
- Las skills de `docs/backend/skills/` son procedimientos: si el procedimiento cambió, actualizalas.
- Los planes vivos están en `docs/Task/`, `docs/sprint02/` y `docs/sprint03/`; esta carpeta
  (`docs/backend/`) describe el estado implementado.
