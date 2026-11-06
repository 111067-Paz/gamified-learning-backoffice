package ar.edu.utn.frc.tup.p4.administration.controllers.audit;

import ar.edu.utn.frc.tup.p4.authz.RequirePermission;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditQueryService;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.BackofficePermissions;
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
 * Administrative audit trail for the ADMIN (HU03, FX-03). Thin layer: the
 * Backoffice serves its own actions, because T01 only exposes the history of
 * its own records and has no service scope to read it.
 */
@RestController
@RequestMapping("${app.api.private-path:/api/backoffice}/audit")
@RequiredArgsConstructor
@Tag(name = "Audit", description = "Administrative audit history of the Backoffice")
public class AdministrativeAuditController {

    /**
     * Reader of the audit the Backoffice keeps.
     */
    private final AdministrativeAuditQueryService auditQueryService;

    /**
     * Lists one page of the administrative audit history.
     *
     * @param query optional filters and pagination
     * @return one page of the history, newest first
     */
    @Operation(
            summary = "Administrative audit history",
            description = "Returns one page of the administrative actions of the Backoffice, newest first: "
                    + "today every global parameter change (PARAMETER_CHANGED), seeds included, and the "
                    + "creation of a parameter definition from the catalogue (PARAMETER_DEFINITION_CREATED). "
                    + "Optional filters by resource (parameter key), actor, event type (one or several, "
                    + "comma separated) and time range (ISO-8601 instants, both ends included). q matches in part, "
                    + "ignoring case but not accents, the key, the name and the author. sort is occurred_at, "
                    + "entity_key, entity_name (the name the row shows: the organization's own definition, "
                    + "else the catalogue's, else the key; the name order ignores case) or actor_id with an "
                    + "optional ,asc or ,desc, "
                    + "ordering the whole history before paging (newest first by default). limit goes "
                    + "from 1 to 100 (50 by default). Each entry names its entity (entity_type, entity_key, "
                    + "summary_label) and carries the value before and after the change (old_value, "
                    + "new_value; old_value is null for a creation and for the first version of a seed). "
                    + "Role: ADMIN only (permission backoffice.audit.read, organization scope).")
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
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @RequirePermission(value = BackofficePermissions.AUDIT_READ, legacyRoles = {"ADMIN"})
    @PreAuthorize(SecurityExpressions.PERSONS_ONLY)
    @GetMapping
    public AuditPageDto findAuditEvents(@Valid @ParameterObject AuditQueryDto query) {
        return auditQueryService.findAuditEvents(query);
    }
}
