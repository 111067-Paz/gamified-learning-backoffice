package ar.edu.utn.frc.tup.p4.administration.controllers.audit;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.services.IdentityAuditClient;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrative audit trail for the ADMIN (HU03). Thin layer: the history
 * lives in T01 (users-service) and is read through IdentityAuditClient.
 */
@RestController
@RequestMapping("${app.api.private-path:/api/backoffice}/audit")
@RequiredArgsConstructor
@Tag(name = "Audit", description = "Historial de auditoria administrativa delegado en T01")
public class AdministrativeAuditController {

    /**
     * Client of the T01 audit history.
     */
    private final IdentityAuditClient identityAuditClient;

    /**
     * Lists one page of the administrative audit history.
     *
     * @param query optional filters and pagination
     * @return the page returned by T01
     */
    @Operation(
            summary = "Historial de auditoria administrativa",
            description = "Devuelve una pagina del historial de auditoria que persiste T01, con filtros "
                    + "opcionales por recurso, actor, tipo de evento y rango de fechas. "
                    + "limit va de 1 a 100 (50 por defecto). Rol: solo ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Pagina del historial {items, total, nextOffset}"),
            @ApiResponse(
                    responseCode = "400",
                    description = "Filtro con formato invalido, por ejemplo una fecha que no es ISO-8601",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Sin identidad del Gateway",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Rol sin permiso",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "502",
                    description = "T01 rechazo la solicitud o respondio con un error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "503",
                    description = "T01 no esta disponible",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.ADMIN)
    @GetMapping
    public AuditPageDto findAuditEvents(@ParameterObject AuditQueryDto query) {
        return identityAuditClient.findAuditEvents(query);
    }
}
