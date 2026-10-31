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

### Registro de organización atestiguado por el Gateway

El Gateway solo deja pasar a una persona cuando Users tiene su organización `ACTIVE` en Redis. Por eso, cuando
una petición de persona autenticada con `X-Organization-Id` (UUID válido) termina **autorizada**, un interceptor
MVC (`afterCompletion`) inserta la organización en `reporting.organization_status` como `ACTIVE` con
`event_timestamp` = epoch, únicamente si falta (`ON CONFLICT DO NOTHING`).

- **Solo peticiones autorizadas:** un 401/403 del filtro de seguridad corta la petición antes del `DispatcherServlet`,
  así que el interceptor ni siquiera corre. Lo que el chequeo de estado del interceptor cubre es el 403 de
  `@PreAuthorize` (resuelto por `GlobalExceptionHandler`): esa petición no registra nada, ni tampoco una que terminó
  con una excepción sin manejar. Un 404 sí registra: la persona fue autorizada y la fila faltante es justamente el
  síntoma que esto corrige.
- Un evento de Users siempre gana: `apply()` reemplaza la fila aunque su timestamp sea anterior al momento de la
  atestación. Una fila existente nunca se sobrescribe, así que la atestación **nunca reactiva** una organización
  `SUSPENDED`: si se pierde el `ORGANIZATION_REACTIVATED` de Users, Reporting la sigue viendo suspendida.
- Los servicios (`X-Principal-Type: service`) no atestiguan, ni tampoco un UUID inválido o ausente.
- Caché por JVM, acotada a 10 000 organizaciones: una organización guardada se omite durante 1 h y una que falló,
  durante 1 min (sin reintento en cada petición). Al vencer, o al llenarse la caché, solo se repite un `INSERT`
  idempotente; con varias instancias cada una hace el suyo. Cualquier fallo se registra en WARN (solo id y clase)
  y no afecta la petición.
- **Modelo de confianza:** la atestación vale lo que valga el aislamiento de red. Con
  `app.security.gateway.shared-secret` vacío (el caso de T01 hoy), quien alcance el puerto de Backoffice sin pasar por
  el Gateway puede forjar las cabeceras de persona y registrar cualquier UUID como `ACTIVE`, con lo que
  `KafkaOrganizationResolver` deja de rechazar sus eventos. Es el mismo supuesto que sostiene al resto de las
  cabeceras de identidad: el puerto no debe ser alcanzable fuera de la red del Gateway.
  Al arrancar con la atestación encendida y el secreto vacío, `OrganizationAttestationWebConfig` deja un `WARN` en el
  log de cada ambiente.
- Es una desviación del camino "solo eventos de ciclo de vida" de `tpi-adopt-organizations`, pendiente de
  confirmar con Identidad y Usuarios. Si Backoffice obtiene lectura del espejo de Redis, la atestación se reemplaza
  por esa lectura.
- **Interruptor:** `reporting.organization-attestation.enabled` (variable `REPORTING_ORGANIZATION_ATTESTATION_ENABLED`,
  `true` por defecto). Con `false` el interceptor no se registra; requiere reiniciar el servicio, no un despliegue
  nuevo. Las filas ya atestiguadas quedan.

#### Reproceso tras el despliegue

La atestación no repara por sí sola `course_organization`: los eventos ya rechazados quedaron en la DLT. Nunca se
registraron en `processed_event`, así que reprocesarlos los aplica; los ya procesados se deduplican.

1. Un administrador abre Backoffice, lo que registra la organización. Verificarlo en `reporting.organization_status`.
2. Con `backoffice-service` detenido, resetear al offset más antiguo el grupo de `ingestion.consumer.group-id`
   (`tema-12-backoffice-group` por defecto) en `courses.events`. Iniciar el servicio y esperar LAG 0.
3. Recién entonces repetir en `challenges.events`. El orden importa: `ChallengeEventConsumer` vuelve a mandar a la
   DLT un evento cuyo curso todavía no está en `course_organization`.
4. Las filas viejas de `ingestion_failure` y los mensajes de la DLT quedan; no se borran solos.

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
| `backoffice.git.organization-repository.read` | bare authority `backoffice.git.organization-repository.read` |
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
| `GIT_ORGANIZATION_REPOSITORY_READER` | `MS` con `backoffice.git.organization-repository.read` |

No se usan reglas ad-hoc en los controllers: si hace falta una nueva, se agrega a
`SecurityExpressions`.

## Matriz de acceso

| Recurso | ADMIN | PROFESSOR | MS con scope |
|---|---|---|---|
| Parámetros (lectura, definiciones, capabilities, defaults, validate) | ✅ | ✅ | ✅ (`parameters.read`) |
| Parámetros (escritura, historial) | ✅ | ❌ | ❌ |
| Definiciones de parámetros (alta) | ✅ | ❌ | ❌ |
| System settings (lectura) | ✅ | ✅ | ✅ |
| System settings (escritura) | ✅ | ❌ | ❌ |
| Git por organización (gestión) | ✅ con contexto de organización | ❌ | ❌ |
| Git por organización (`/resolved`) | ❌ | ❌ | ✅ (`git.organization-repository.read`) + `organization_id` |
| Auditoría | ✅ | ❌ | ❌ |
| LLM (todo) | ✅ | ❌ | ❌ |
| Contratos, frescura, ingesta | ✅ | ❌ | ❌ |
| Reportes, plantillas, panel, CSAT, exportaciones | ✅ | ✅ | ❌ |
| `GET /reports/platform` y su export | ✅ | ❌ | ❌ |
| Alertas (consulta, notificar, manuales) | ✅ | ✅ | ❌ |
| Umbrales de alerta | ✅ | ❌ | ❌ |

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

## Callback público de GitHub App (integración Git por organización)

- La ruta `GET /api/backoffice/public/git-integrations/github/callback` es pública a nivel de
  transporte: no lleva headers de identidad del Gateway y se autoriza sólo con el `state` de único
  uso, aleatorio y persistido como SHA-256. Un `state` ajeno no se valida como propio: se inspecciona
  su formato y hash (incluidos los legacy) sólo para decidir si pertenece a Backoffice y, si no
  pertenece y `GIT_COURSE_CALLBACK_URL` está configurado, se reenvía a Cursos; si la variable está
  vacía, aplica el resultado de error previo.
- El `state` **identifica el tenant solicitante**: el flujo persistido guarda el `organization_id`
  que lo inició desde el contexto confiable del Gateway. El callback nunca toma el tenant de la
  sesión del navegador ni de un `organization_id` enviado en el callback.
- **Límite abierto (P1):** el `state` no acredita la **propiedad externa** de la instalación. El
  verificador actual (Prácticos vía Gateway) sólo comprueba que la instalación existe para la App,
  que tiene un login de organización de GitHub y que `target_type=Organization`; no devuelve ni
  compara el tenant de AulaQuest. Por eso un callback con el `installation_id` de A y un `state`
  válido de B podría asociar la instalación de A a B si A todavía no tiene fila local.
  `UNIQUE (installation_id)` sólo bloquea al segundo solicitante; no demuestra propiedad.
- La política de producto es **primer registro gana**, confirmada por Kron el 2026-10-30:
  `installation_id` único, sin prueba de ownership externo. Ese caso es el comportamiento aceptado,
  no un defecto que este alcance corrija. El criterio P1 del reviewer (que el primer callback no
  pueda apropiarse de una instalación externa aún no local) sigue **abierto y sin satisfacer**,
  pendiente de una nueva revisión; un mecanismo nuevo de acreditación no forma parte del alcance
  decidido ahora. La entrega actual no autoriza deploy, cambios en datos vivos ni operación legacy
  manual; ese límite es de la entrega, no un gate derivado de P1.
- La lectura M2M exige `ROLE_MS` y el scope exacto `backoffice.git.organization-repository.read`, y
  filtra por el `organization_id` que envía el llamador; no prueba que el llamador esté autorizado
  para esa organización ni la propiedad externa de la instalación. La audiencia `backoffice-service`
  la valida el Gateway.

## Rate limiting

El rate limiting y el `429` con `Retry-After` son responsabilidad del **Gateway**. El Backoffice no
implementa un limitador propio; sí usa `Idempotency-Key` para que un reintento no duplique
operaciones.

## CSRF, sesiones y CORS

- `csrf` deshabilitado y sesiones `STATELESS`: no hay cookies de sesión en este servicio.
- CORS no se configura acá: el navegador habla con el Gateway/Frontend, no directo con el
  Backoffice.
