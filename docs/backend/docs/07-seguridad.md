# 07 — Seguridad

> Modelo real: **el Gateway autentica, el Backoffice autoriza**. El servicio no valida JWT ni
> maneja contraseñas, 2FA ni cuentas: todo eso es del Tema 01.

## Frontera de confianza

```text
Cliente → API Gateway (T01)
            · valida firma, vigencia y exp del JWT
            · descarta los headers de identidad que mande el cliente
            · inyecta los headers derivados del token
         → backoffice-service (red interna)
            · GatewayAuthenticationFilter traduce headers a SecurityContext
            · @PreAuthorize autoriza el caso de uso
```

- El Backoffice **no descarga JWKS ni valida firmas**.
- El puerto del servicio **no debe ser alcanzable desde fuera** de la red de plataforma (Docker
  networks + ACL de Tailscale).
- Defensa en profundidad opcional: `app.security.gateway.shared-secret`. Vacío (decisión de T01 al
  06/10) ⇒ la confianza es el aislamiento de red; con valor, se exige el header
  `X-Gateway-Auth` y se comparan los secretos en tiempo constante.

## Headers de identidad

| Header | Contenido | Se usa para |
|---|---|---|
| `X-Principal-Type` | `user` o `service` | Elegir cómo autenticar |
| `X-User-Id` | ID del usuario | Principal y auditoría |
| `X-User-Roles` | Roles de persona separados por coma | Autoridades `ROLE_*` |
| `X-Service-Id` | ID del microservicio llamador | Principal del servicio |
| `X-Service-Scopes` | Roles y scopes del servicio | `ROLE_MS` + authorities de scope |
| `traceparent` | Traza W3C | MDC `traceparent` |
| `X-Request-Id` | Correlación | MDC `requestId`, outbox y llamadas salientes |

`X-Request-Id` solo se acepta si cumple `[A-Za-z0-9._-]{1,64}`; si no, se descarta (no se refleja
en logs).

## Roles y autoridades

Roles de persona reconocidos: **`ADMIN`, `GESTOR`, `PROFESSOR`, `STUDENT`**.

- `PROFESOR` y `ALUMNO` **no** son válidos: el contrato v3 usa `PROFESSOR` y `STUDENT`.
- Un rol desconocido se descarta con warning y no llega al `SecurityContext`.
- No existe el rol `AUDITOR`: la auditoría es potestad de `ADMIN`.
- No hay sub-niveles de ADMIN.

Rol de servicio: **`MS`**, que viaja **dentro de `X-Service-Scopes`** (junto con los scopes), nunca
en `X-User-Roles`. Un token de servicio sin `MS` queda autenticado con sus scopes pero sin
`ROLE_MS`.

### Scopes aceptados

| Scope | Autoridad resultante |
|---|---|
| `backoffice.parameters.read` | bare authority `backoffice.parameters.read` |
| `backoffice.git.global-repository.read` | bare authority `backoffice.git.global-repository.read` |
| `READ_PARAMS` (legacy) | `SCOPE_READ_PARAMS` |

Los scopes de otros servicios que viajan en el mismo token se descartan en silencio (nivel debug):
no son un error, simplemente no aplican acá.

## Expresiones de autorización

`configs.security.SecurityExpressions` centraliza las reglas:

| Constante | Regla |
|---|---|
| `ADMIN` | `hasRole('ADMIN')` |
| `ADMIN_OR_PROFESSOR` | `hasAnyRole('ADMIN','PROFESSOR')` |
| `PARAMETER_READERS` | ADMIN/PROFESSOR, o `MS` con `backoffice.parameters.read` o `SCOPE_READ_PARAMS` |
| `GIT_GLOBAL_REPOSITORY_READER` | ADMIN, o `MS` con `backoffice.git.global-repository.read` |

No se usan reglas ad-hoc en los controllers: si hace falta una nueva, se agrega a
`SecurityExpressions`.

## Matriz de acceso

| Recurso | ADMIN | PROFESSOR | MS con scope |
|---|---|---|---|
| Parámetros (lectura, definiciones, capabilities, defaults, validate) | ✅ | ✅ | ✅ (`parameters.read`) |
| Parámetros (escritura, historial) | ✅ | ❌ | ❌ |
| Definiciones de parámetros (alta) | ✅ | ❌ | ❌ |
| System settings (lectura) | ✅ | ✅ | ✅ (sin scope específico) |
| System settings (escritura) | ✅ | ❌ | ❌ |
| Git global (gestión) | ✅ | ❌ | ❌ |
| Git global (`/resolved`) | ✅ | ❌ | ✅ (`git.global-repository.read`) |
| Auditoría | ✅ | ❌ | ❌ |
| LLM (todo) | ✅ | ❌ | ❌ |
| Contratos, frescura, ingesta | ✅ | ❌ | ❌ |
| Reportes, plantillas, panel, CSAT, exportaciones | ✅ | ✅ | ❌ |
| `GET /reports/platform/overview` | ✅ | ❌ | ❌ |
| Baja lógica de alertas de monitoreo | ✅ | ❌ | ❌ |
| `GET /reports/platform` y su export | ✅ | ❌ | ❌ |
| Alertas (consulta, notificar, manuales) | ✅ | ✅ | ❌ |
| Umbrales de alerta | ✅ | ❌ | ❌ |

`SystemSettingController.SETTINGS_READERS` usa `isAuthenticated()`: GESTOR y STUDENT también
pueden leer los settings para inicializar la interfaz. Esa excepción no habilita gestión,
reportes ni la lectura de parámetros.

## RLS para reportes

- `reporting` aplica **Row Level Security** con `ENABLE` + `FORCE` en las tablas de reportes.
- El alcance se resuelve en el servidor: ADMIN ⇒ `ALL`; PROFESSOR ⇒ los cursos donde T02 confirma
  pertenencia docente.
- El parámetro de sesión `app.current_course` se fija por transacción; no viaja en headers.
- Si la verificación de pertenencia está habilitada y T02 falla, la respuesta es **403**, no una
  lectura sin filtro.
- La app debe usar un rol de base **sin `SUPERUSER` ni `BYPASSRLS`** (`backoffice_rls` por defecto).

## Secretos

- **Nada de secretos versionados.** `application.properties` solo contiene placeholders.
- `spring.config.import=optional:file:/run/secrets/app.env[.properties]` permite que Vault Agent
  renderice los secretos en despliegue; en local es opcional.
- Variables sensibles: `SPRING_DATASOURCE_PASSWORD`/`DB_PASSWORD`, `SERVICE_CLIENT_SECRET`
  (`APP_CLIENT_SECRET`), `GATEWAY_SHARED_SECRET`, `GIT_APP_SLUG` y la clave privada de la GitHub App
  (vive en Vault de Prácticos, no en este repo).
- Las credenciales de proveedores LLM se envían a T07; la API local solo devuelve identificador,
  nombre y estado. Nunca se loguea una API key ni un token.
- El token de servicio se pide por `client_credentials` a T01
  (`/api/users/public/auth/token`) y se cachea por scope con skew de expiración.

## Qué no se expone

- Stack traces, SQL, prompts internos, claves, tokens, contraseñas ni PII.
- Detalles de health (`management.endpoint.health.show-details=never`).
- El cuerpo de excepciones inesperadas se reemplaza por `INTERNAL_ERROR` genérico; el detalle queda
  en el log del servidor.

## Errores de seguridad

- **401** `UNAUTHENTICATED`: falta identidad o es inválida.
- **403** `FORBIDDEN`: identidad válida sin permiso.
- Ambos se emiten como `application/problem+json` desde `ErrorApiSecurityHandler` (ocurren en la
  cadena de filtros, antes del `DispatcherServlet`).

## Rate limiting

El rate limiting y el `429` con `Retry-After` son responsabilidad del **Gateway**. El Backoffice no
implementa un limitador propio; sí usa `Idempotency-Key` para que un reintento no duplique
operaciones.

## CSRF, sesiones y CORS

- `csrf` deshabilitado y sesiones `STATELESS`: no hay cookies de sesión en este servicio.
- CORS no se configura acá: el navegador habla con el Gateway/Frontend, no directo con el
  Backoffice.

## Integraciones recientes y límite de alcance

- La siembra de vidas usa el Gateway y `accounting.account.read`, audiencia
  `accounting-service`. Está declarada en `tpi-integration.yml`; hay que comprobar el grant
  efectivo del despliegue antes de encender `REPORTING_T08_LIVES_ENABLED`.
- Git global verifica la instalación por Prácticos con
  `practical-challenge.github.installation.verify`; la organización proviene del verificador.
  Reenviar callbacks ajenos a Cursos es un `302` del navegador, no una llamada M2M ni un scope
  nuevo. Solo Cursos consume y valida su propio `state`.
- El aislamiento vigente es por curso. Multi-organización, `X-Organization-Id`,
  `@RequirePermission` y permisos `backoffice.*` siguen en la PR #232 abierta; no están
  operativos en este corte de `develop`. `GESTOR` tampoco habilita el resumen global.
