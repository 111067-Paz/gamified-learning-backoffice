package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for the global parameters registry (HU01).
 * Thin layer: validates the input and delegates to the use case port.
 * The contract is described in {@code docs/openapi/administration-parameters.yaml}.
 */
@RestController
@RequestMapping("/api/administration/parameters")
@RequiredArgsConstructor
@Tag(name = "Parameters", description = "Catalogo vigente y modificacion de parametros globales")
public class ParameterController {

    /**
     * Use case port for the parameters registry.
     */
    private final GlobalParameterService parameterService;

    /**
     * Lists the current catalog of parameters.
     * @return the current value and version of every parameter
     */
    @Operation(
            summary = "Catalogo vigente de parametros",
            description = "Devuelve el valor vigente y la version de cada parametro. Roles: ADMIN, PROFESOR. "
                    + "Nunca expone quien lo modifico ni el historial.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Catalogo vigente"),
            @ApiResponse(
                    responseCode = "403",
                    description = "Rol sin permiso",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'PROFESOR') or hasAuthority('SCOPE_READ_PARAMS')")
    @GetMapping
    public List<ParameterResponseDto> findAll() {
        return parameterService.findAll();
    }

    /**
     * Gets the current value of one parameter.
     * @param key parameter identifier, e.g. "PAR-01"
     * @return the current value and version of the parameter
     */
    @Operation(
            summary = "Valor vigente de un parametro",
            description = "Devuelve el valor vigente y la version del parametro. Roles: ADMIN, PROFESOR. "
                    + "Nunca expone quien lo modifico ni el historial.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Valor vigente del parametro"),
            @ApiResponse(
                    responseCode = "403",
                    description = "Rol sin permiso",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "El parametro no existe en el registro",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'PROFESOR') or hasAuthority('SCOPE_READ_PARAMS')")
    @GetMapping("/{key}")
    public ParameterResponseDto findByKey(
            @Parameter(description = "Identificador del parametro en el registro (PAR-XX)", example = "PAR-13")
            @PathVariable("key") String key) {
        return parameterService.findByKey(key);
    }

    /**
     * Modifies a parameter, going forward and creating a new version.
     * @param key parameter identifier, e.g. "PAR-01"
     * @param idempotencyKey client generated key used to deduplicate retries
     * @param actorId identifier of the acting user, injected by the gateway
     * @param request new value and reason for the change
     * @return the resulting value and version
     */
    @Operation(
            summary = "Modificar un parametro",
            description = "Crea una nueva version con el valor indicado; aplica de inmediato y hacia adelante. "
                    + "Rol: solo ADMIN. Reenviar la misma Idempotency-Key devuelve el resultado anterior sin "
                    + "crear otra version.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Parametro modificado; devuelve el valor y la version resultantes"),
            @ApiResponse(
                    responseCode = "400",
                    description = "Falta Idempotency-Key, cuerpo invalido o valor fuera de rango",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Rol sin permiso; no se modifica nada",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "El parametro no existe en el registro",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{key}")
    public ParameterResponseDto update(
            @Parameter(description = "Identificador del parametro en el registro (PAR-XX)", example = "PAR-13")
            @PathVariable("key") String key,
            @Parameter(description = "Clave de idempotencia generada por el cliente (se recomienda UUID v4)")
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Parameter(hidden = true) @RequestHeader("X-User-Id") String actorId,
            @Valid @RequestBody UpdateParameterRequestDto request) {
        return parameterService.update(key, request, idempotencyKey, actorId);
    }

    /**
     * Gets the historical audit log of a parameter.
     * @param key parameter identifier, e.g. "PAR-13"
     * @return list of versions and change reasons, from newest to oldest
     */
    @Operation(
            summary = "Historial de versiones de un parametro",
            description = "Devuelve el historial inmutable de cambios con valores previos, motivo y autor. Rol: solo ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Historial cronologico de versiones"),
            @ApiResponse(
                    responseCode = "403",
                    description = "Rol sin permiso; requiere ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "El parametro no existe en el registro",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal Server Error",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{key}/history")
    public List<ParameterHistoryResponseDto> findHistoryByKey(
            @Parameter(description = "Identificador del parametro en el registro (PAR-XX)", example = "PAR-13")
            @PathVariable("key") String key) {
        return parameterService.findHistoryByKey(key);
    }
}
