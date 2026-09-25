package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Traduce los rechazos de la cadena de Spring Security al DTO ErrorApi.
 * El GlobalExceptionHandler no alcanza estos casos porque ocurren en la
 * cadena de filtros, antes de que intervenga el DispatcherServlet.
 */
@RequiredArgsConstructor
public final class ErrorApiSecurityHandler
        implements AuthenticationEntryPoint, AccessDeniedHandler {

    /** Mensaje devuelto cuando el borde no reconoce una identidad. */
    private static final String UNAUTHORIZED_MESSAGE =
            "Credenciales ausentes o invalidas";

    /** Mensaje devuelto cuando la identidad no tiene permisos. */
    private static final String FORBIDDEN_MESSAGE =
            "Acceso denegado o permisos insuficientes";

    /** Logger del manejador de errores de seguridad. */
    private static final Logger LOG =
            LoggerFactory.getLogger(ErrorApiSecurityHandler.class);

    /** Serializador usado para escribir el cuerpo ErrorApi. */
    private final ObjectMapper objectMapper;

    /**
     * Responde 401 cuando la peticion no trae una identidad valida.
     * @param request peticion HTTP rechazada
     * @param response respuesta HTTP a completar
     * @param authException causa del rechazo
     */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        LOG.warn("Peticion sin identidad valida del Gateway");
        write(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_MESSAGE);
    }

    /**
     * Responde 403 cuando la identidad no alcanza para el recurso.
     * @param request peticion HTTP rechazada
     * @param response respuesta HTTP a completar
     * @param accessDeniedException causa del rechazo
     */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        LOG.warn("Acceso denegado por autorizacion local");
        write(response, HttpStatus.FORBIDDEN, FORBIDDEN_MESSAGE);
    }

    /**
     * Escribe el cuerpo ErrorApi con el estado HTTP indicado.
     * @param response respuesta HTTP a completar
     * @param status estado HTTP a devolver
     * @param message descripcion legible del rechazo
     */
    private void write(HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        ErrorApi body = ErrorApi.builder()
                .timestamp(LocalDateTime.now().format(DateTimeFormatter.ISO_DATE_TIME))
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .build();
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
