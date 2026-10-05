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
import jakarta.validation.Valid;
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
@Tag(name = "Audit", description = "Administrative audit history delegated to T01")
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
            summary = "Administrative audit history",
            description = "Returns one page of the audit history stored by T01, with optional filters by "
                    + "resource, actor, event type and time range (ISO-8601 instants). "
                    + "limit goes from 1 to 100 (50 by default). Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Page of the history {items, total, next_offset}"),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid filter, such as a date that is not ISO-8601 or a limit out of range",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "No Gateway identity",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Role without permission",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "502",
                    description = "T01 rejected the request, does not expose the history or answered with an error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "503",
                    description = "T01 is not available",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize(SecurityExpressions.ADMIN)
    @GetMapping
    public AuditPageDto findAuditEvents(@Valid @ParameterObject AuditQueryDto query) {
        return identityAuditClient.findAuditEvents(query);
    }
}
