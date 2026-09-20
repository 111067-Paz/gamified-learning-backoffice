package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.IdentityServiceException;
import ar.edu.utn.frc.tup.p4.administration.services.IdentityAuditClient;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import java.net.URI;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Cliente REST del historial de auditoria del Tema 01 (US-03 T2).
 * Llama a T01 a traves del Gateway propagando el contexto de identidad
 * y la correlacion de la peticion en curso.
 */
@Service
@RequiredArgsConstructor
public class IdentityAuditClientImpl implements IdentityAuditClient {

    /** Ruta del contrato de lectura de auditoria de T01. */
    private static final String AUDIT_PATH = "/api/users/audit";

    /** Ruta del detalle de un evento de auditoria de T01. */
    private static final String AUDIT_BY_ID_PATH = AUDIT_PATH + "/{eventId}";

    /** Nombre del filtro por recurso auditado. */
    private static final String PARAM_RESOURCE = "resource";

    /** Nombre del filtro por actor. */
    private static final String PARAM_ACTOR_ID = "actorId";

    /** Nombre del filtro por tipo de evento. */
    private static final String PARAM_EVENT_TYPE = "eventType";

    /** Nombre del filtro de inicio del rango temporal. */
    private static final String PARAM_FROM = "from";

    /** Nombre del filtro de fin del rango temporal. */
    private static final String PARAM_TO = "to";

    /** Nombre del parametro de tamanio de pagina. */
    private static final String PARAM_LIMIT = "limit";

    /** Nombre del parametro de desplazamiento. */
    private static final String PARAM_OFFSET = "offset";

    /** Tamanio de pagina por defecto acordado con T01. */
    private static final int DEFAULT_LIMIT = 50;

    /** Tamanio de pagina maximo acordado con T01. */
    private static final int MAX_LIMIT = 100;

    /** Tamanio de pagina minimo aceptado. */
    private static final int MIN_LIMIT = 1;

    /** Desplazamiento inicial por defecto. */
    private static final int DEFAULT_OFFSET = 0;

    /** Tipo de actor usado al delegar la identidad de una persona. */
    private static final String PRINCIPAL_TYPE_USER = "user";

    /** Prefijo que Spring Security agrega a los roles. */
    private static final String ROLE_PREFIX = "ROLE_";

    /** Separador de roles en el header de identidad. */
    private static final String ROLE_SEPARATOR = ",";

    /** Cliente HTTP apuntado al Gateway de plataforma. */
    private final RestClient identityRestClient;

    /**
     * Consulta una pagina del historial de auditoria de T01.
     * @param query filtros y paginacion de la consulta
     * @return pagina con items, total y offset siguiente
     */
    @Override
    public AuditPageDto findAuditEvents(AuditQueryDto query) {
        AuditQueryDto effectiveQuery = query == null ? AuditQueryDto.builder().build() : query;
        return execute(() -> identityRestClient.get()
                .uri(uriBuilder -> buildAuditUri(uriBuilder, effectiveQuery))
                .headers(this::applyDelegatedContext)
                .retrieve()
                .body(AuditPageDto.class));
    }

    /**
     * Consulta el detalle de un evento de auditoria de T01.
     * @param eventId identificador del evento a recuperar
     * @return el registro de auditoria solicitado
     */
    @Override
    public AuditEntryDto findAuditEventById(String eventId) {
        if (!StringUtils.hasText(eventId)) {
            throw new IllegalArgumentException("El identificador del evento es obligatorio");
        }
        return execute(() -> identityRestClient.get()
                .uri(AUDIT_BY_ID_PATH, eventId)
                .headers(this::applyDelegatedContext)
                .retrieve()
                .body(AuditEntryDto.class));
    }

    /**
     * Arma la URI de consulta con los filtros y la paginacion.
     * @param uriBuilder constructor de URI relativo al Gateway
     * @param query filtros ya normalizados de la consulta
     * @return la URI final de la llamada a T01
     */
    private URI buildAuditUri(UriBuilder uriBuilder, AuditQueryDto query) {
        uriBuilder.path(AUDIT_PATH);
        addParam(uriBuilder, PARAM_RESOURCE, query.getResource());
        addParam(uriBuilder, PARAM_ACTOR_ID, query.getActorId());
        addParam(uriBuilder, PARAM_EVENT_TYPE, query.getEventType());
        if (query.getFrom() != null) {
            uriBuilder.queryParam(PARAM_FROM, query.getFrom().toString());
        }
        if (query.getTo() != null) {
            uriBuilder.queryParam(PARAM_TO, query.getTo().toString());
        }
        uriBuilder.queryParam(PARAM_LIMIT, normalizeLimit(query.getLimit()));
        uriBuilder.queryParam(PARAM_OFFSET, normalizeOffset(query.getOffset()));
        return uriBuilder.build();
    }

    /**
     * Agrega un filtro opcional solo si tiene contenido.
     * @param uriBuilder constructor de URI en construccion
     * @param name nombre del parametro de consulta
     * @param value valor candidato del parametro
     */
    private void addParam(UriBuilder uriBuilder, String name, String value) {
        if (StringUtils.hasText(value)) {
            uriBuilder.queryParam(name, value);
        }
    }

    /**
     * Acota el tamanio de pagina al rango acordado con T01.
     * @param limit tamanio de pagina solicitado
     * @return tamanio de pagina dentro del rango permitido
     */
    private int normalizeLimit(Integer limit) {
        if (limit == null || limit < MIN_LIMIT) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    /**
     * Descarta desplazamientos negativos o ausentes.
     * @param offset desplazamiento solicitado
     * @return desplazamiento valido para la consulta
     */
    private int normalizeOffset(Integer offset) {
        if (offset == null || offset < DEFAULT_OFFSET) {
            return DEFAULT_OFFSET;
        }
        return offset;
    }

    /**
     * Propaga identidad y correlacion hacia el Gateway.
     * @param headers cabeceras de la llamada saliente
     */
    private void applyDelegatedContext(HttpHeaders headers) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            headers.set(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, PRINCIPAL_TYPE_USER);
            headers.set(GatewayAuthenticationFilter.HEADER_USER_ID, authentication.getName());
            String roles = delegatedRoles(authentication);
            if (StringUtils.hasText(roles)) {
                headers.set(GatewayAuthenticationFilter.HEADER_USER_ROLES, roles);
            }
        }
        headers.set(GatewayAuthenticationFilter.HEADER_REQUEST_ID, currentRequestId());
        String traceparent = MDC.get(GatewayAuthenticationFilter.MDC_TRACEPARENT);
        if (StringUtils.hasText(traceparent)) {
            headers.set(GatewayAuthenticationFilter.HEADER_TRACEPARENT, traceparent);
        }
    }

    /**
     * Reconstruye los roles sin el prefijo de Spring Security.
     * @param authentication identidad local derivada del borde
     * @return roles separados por coma, vacio si no hay ninguno
     */
    private String delegatedRoles(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .collect(Collectors.joining(ROLE_SEPARATOR));
    }

    /**
     * Recupera la correlacion vigente o genera una nueva.
     * @return identificador de correlacion para la llamada saliente
     */
    private String currentRequestId() {
        String requestId = MDC.get(GatewayAuthenticationFilter.MDC_REQUEST_ID);
        return StringUtils.hasText(requestId) ? requestId : UUID.randomUUID().toString();
    }

    /**
     * Ejecuta la llamada traduciendo los fallos del upstream.
     * @param call invocacion HTTP a ejecutar
     * @param <T> tipo de la respuesta esperada
     * @return el cuerpo devuelto por T01
     */
    private <T> T execute(Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException upstreamError) {
            throw translate(upstreamError);
        } catch (ResourceAccessException transportError) {
            throw new IdentityServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El servicio de identidad no esta disponible", transportError);
        }
    }

    /**
     * Traduce el error del upstream conservando su semantica.
     * @param upstreamError respuesta de error devuelta por T01
     * @return excepcion propia con el estado HTTP adecuado
     */
    private IdentityServiceException translate(RestClientResponseException upstreamError) {
        HttpStatusCode status = upstreamError.getStatusCode();
        if (status.is4xxClientError()) {
            return new IdentityServiceException(status,
                    "El servicio de identidad rechazo la operacion", upstreamError);
        }
        return new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                "El servicio de identidad respondio con un error", upstreamError);
    }
}
