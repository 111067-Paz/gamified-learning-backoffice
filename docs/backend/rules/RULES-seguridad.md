# RULES — Seguridad

> El Gateway (T01) **autentica**; el Backoffice **autoriza**. El Backoffice no valida firmas JWT,
> no descarga JWKS y no emite tokens de usuario.

1. **Identidad por headers de confianza.** El `GatewayAuthenticationFilter` lee
   `X-Principal-Type`, `X-User-Id`, `X-User-Roles` y `X-Service-Scopes`. Un header ausente o un rol
   desconocido no llega al `SecurityContext`.
2. **Roles válidos:** `ADMIN`, `GESTOR`, `PROFESSOR`, `STUDENT`. El rol de servicio es `MS` y
   **no** es un rol de persona. `PROFESOR` y `ALUMNO` en español no existen.
3. **No existe el rol `AUDITOR`.** Auditar es potestad de `ADMIN`.
4. **El alcance global `ALL` se deriva del rol `ADMIN` en el servidor.** Nunca se acepta `ALL`
   desde un header o query param de un usuario no admin.
5. **Autorización por endpoint** con `SecurityExpressions` (`ADMIN`, `ADMIN_OR_PROFESSOR`,
   `PARAMETER_READERS`, etc.) y `@PreAuthorize`. Todo endpoint nuevo declara su autorización.
6. **Servicios:** un `MS` se autoriza por **scope** (`X-Service-Scopes`), no por rol. Los scopes
   viajan sin el prefijo `SCOPE_`. Para parámetros, el scope acordado es
   `backoffice.parameters.read`.
7. **401 y 403 los emite `ErrorApiSecurityHandler`** en la cadena de filtros, con el mismo contrato
   `ProblemDetail` que el resto del API. No devuelvas HTML ni un body distinto.
8. **Origen del Gateway:** `GATEWAY_SHARED_SECRET` debe existir en `prod` (puede estar vacío). Con
   un valor, el filtro exige `X-Gateway-Auth` y descarta la identidad de quien no lo traiga. La
   confianza base es el aislamiento de red: el puerto del micro **no** se publica fuera de la red
   de la plataforma.
9. **RLS en reportes:** `ReportScopeResolver` aplica `app.current_course` y el rol
   `backoffice_rls` en cada transacción de `reporting`. La app **no** debe conectarse como
   superusuario ni con `BYPASSRLS`: `FORCE ROW LEVEL SECURITY` no protege contra eso.
10. **La autorización de negocio se revalida en el servicio**, no solo en el controller. Que el
    frontend oculte un botón no hace imposible la operación.
11. **Secretos fuera del repo.** Todo secreto entra por variable de entorno o por
    `/run/secrets/app.env` (Vault Agent). Nunca en `application.properties` ni en el compose.
    El `SERVICE_CLIENT_SECRET` vacío **no** es "ausente" para Spring: no lo declares vacío o tapará
    el valor de Vault.
12. **No loguear** contraseñas, tokens, API keys, prompts internos, SQL ni PII innecesaria. Las
    credenciales de proveedores se muestran enmascaradas (`sk-****`).
13. **Idempotency-Key** obligatoria en las mutaciones críticas (cambio de parámetro, avisos
    manuales, alta de definiciones). Un reintento no puede duplicar el efecto ni el evento.
14. **El Backoffice no gestiona cuentas, contraseñas, 2FA ni recuperación de ADMIN.** Eso es de T01.
