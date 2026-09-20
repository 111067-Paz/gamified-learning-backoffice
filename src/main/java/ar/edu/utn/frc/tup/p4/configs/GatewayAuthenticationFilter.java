package ar.edu.utn.frc.tup.p4.configs;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NoArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Filtro de borde del Backoffice (US-03 T1).
 * Traduce los headers de confianza que inyecta el Gateway de T01 en una
 * autenticacion local. Nunca valida firmas ni expiracion de JWT: esa es
 * potestad exclusiva del Gateway.
 */
@NoArgsConstructor
public final class GatewayAuthenticationFilter extends OncePerRequestFilter {

    /** Header con el tipo de actor propagado por el Gateway. */
    public static final String HEADER_PRINCIPAL_TYPE = "X-Principal-Type";

    /** Header con el identificador del usuario autenticado. */
    public static final String HEADER_USER_ID = "X-User-Id";

    /** Header con los roles confirmados, separados por comas. */
    public static final String HEADER_USER_ROLES = "X-User-Roles";

    /** Header con el identificador del microservicio llamador. */
    public static final String HEADER_SERVICE_ID = "X-Service-Id";

    /** Header con los scopes del microservicio, separados por comas. */
    public static final String HEADER_SERVICE_SCOPES = "X-Service-Scopes";

    /** Header de correlacion de la peticion. */
    public static final String HEADER_REQUEST_ID = "X-Request-Id";

    /** Header de trazabilidad distribuida W3C. */
    public static final String HEADER_TRACEPARENT = "traceparent";

    /** Clave de MDC para correlacionar los logs de una peticion. */
    public static final String MDC_REQUEST_ID = "requestId";

    /** Clave de MDC para la traza distribuida W3C. */
    public static final String MDC_TRACEPARENT = HEADER_TRACEPARENT;

    /** Valor de tipo de actor para una persona. */
    private static final String PRINCIPAL_TYPE_USER = "user";

    /** Valor de tipo de actor para un microservicio. */
    private static final String PRINCIPAL_TYPE_SERVICE = "service";

    /** Prefijo que Spring Security exige para los roles. */
    private static final String ROLE_PREFIX = "ROLE_";

    /** Prefijo de autoridad para los scopes de microservicio. */
    private static final String SCOPE_PREFIX = "SCOPE_";

    /** Rol asignado a los llamadores de tipo microservicio. */
    private static final String ROLE_SERVICE = "MS";

    /** Separador de roles y de scopes dentro de un header. */
    private static final String VALUE_SEPARATOR = ",";

    /** Roles de persona aceptados por el contrato cerrado con T01. */
    private static final Set<String> ALLOWED_USER_ROLES =
            Set.of("ADMIN", "PROFESOR", "ALUMNO");

    /** Logger del filtro de borde. */
    private static final Logger LOG =
            LoggerFactory.getLogger(GatewayAuthenticationFilter.class);

    /**
     * Puebla el SecurityContext a partir de los headers del Gateway.
     * @param request peticion HTTP entrante
     * @param response respuesta HTTP saliente
     * @param filterChain cadena de filtros a continuar
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        populateCorrelation(request);
        try {
            authenticate(request);
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_REQUEST_ID);
            MDC.remove(MDC_TRACEPARENT);
        }
    }

    /**
     * Copia los identificadores de correlacion al MDC de logging.
     * @param request peticion HTTP entrante
     */
    private void populateCorrelation(HttpServletRequest request) {
        String requestId = header(request, HEADER_REQUEST_ID);
        if (StringUtils.hasText(requestId)) {
            MDC.put(MDC_REQUEST_ID, requestId);
        }
        String traceparent = header(request, HEADER_TRACEPARENT);
        if (StringUtils.hasText(traceparent)) {
            MDC.put(MDC_TRACEPARENT, traceparent);
        }
    }

    /**
     * Deriva la identidad local segun el tipo de actor recibido.
     * @param request peticion HTTP entrante
     */
    private void authenticate(HttpServletRequest request) {
        String principalType = header(request, HEADER_PRINCIPAL_TYPE);
        if (!StringUtils.hasText(principalType)) {
            return;
        }
        String normalized = principalType.toLowerCase(Locale.ROOT);
        if (PRINCIPAL_TYPE_USER.equals(normalized)) {
            authenticateUser(request);
        } else if (PRINCIPAL_TYPE_SERVICE.equals(normalized)) {
            authenticateService(request);
        } else {
            LOG.warn("Tipo de actor desconocido en el borde de seguridad");
        }
    }

    /**
     * Autentica a una persona a partir de su identificador y roles.
     * @param request peticion HTTP entrante
     */
    private void authenticateUser(HttpServletRequest request) {
        String userId = header(request, HEADER_USER_ID);
        List<GrantedAuthority> authorities =
                userAuthorities(header(request, HEADER_USER_ROLES));
        if (!StringUtils.hasText(userId) || authorities.isEmpty()) {
            LOG.warn("Identidad de usuario incompleta o sin roles validos");
            return;
        }
        register(request, userId, authorities);
    }

    /**
     * Autentica a un microservicio y traduce sus scopes a autoridades.
     * @param request peticion HTTP entrante
     */
    private void authenticateService(HttpServletRequest request) {
        String serviceId = header(request, HEADER_SERVICE_ID);
        if (!StringUtils.hasText(serviceId)) {
            LOG.warn("Llamada de microservicio sin identificador");
            return;
        }
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + ROLE_SERVICE));
        addScopes(authorities, header(request, HEADER_SERVICE_SCOPES));
        register(request, serviceId, authorities);
    }

    /**
     * Traduce los roles del header a autoridades conocidas.
     * @param rawRoles contenido crudo del header de roles
     * @return autoridades validas, vacia si ninguna es reconocida
     */
    private List<GrantedAuthority> userAuthorities(String rawRoles) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (!StringUtils.hasText(rawRoles)) {
            return authorities;
        }
        for (String role : rawRoles.split(VALUE_SEPARATOR)) {
            String candidate = role.trim().toUpperCase(Locale.ROOT);
            if (ALLOWED_USER_ROLES.contains(candidate)) {
                authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + candidate));
            } else if (StringUtils.hasText(candidate)) {
                LOG.warn("Rol no reconocido descartado en el borde");
            }
        }
        return authorities;
    }

    /**
     * Agrega los scopes declarados por el microservicio llamador.
     * @param authorities coleccion destino de autoridades
     * @param rawScopes contenido crudo del header de scopes
     */
    private void addScopes(List<GrantedAuthority> authorities, String rawScopes) {
        if (!StringUtils.hasText(rawScopes)) {
            return;
        }
        for (String scope : rawScopes.split(VALUE_SEPARATOR)) {
            String candidate = scope.trim().toUpperCase(Locale.ROOT);
            if (StringUtils.hasText(candidate)) {
                authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + candidate));
            }
        }
    }

    /**
     * Registra la autenticacion derivada en el SecurityContext.
     * @param request peticion HTTP entrante
     * @param principal identificador del actor autenticado
     * @param authorities autoridades derivadas del borde
     */
    private void register(HttpServletRequest request, String principal,
                          List<GrantedAuthority> authorities) {
        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities);
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    /**
     * Lee un header y descarta los espacios sobrantes.
     * @param request peticion HTTP entrante
     * @param name nombre del header a leer
     * @return valor recortado o null si el header no viene
     */
    private String header(HttpServletRequest request, String name) {
        String value = request.getHeader(name);
        return value == null ? null : value.trim();
    }
}
