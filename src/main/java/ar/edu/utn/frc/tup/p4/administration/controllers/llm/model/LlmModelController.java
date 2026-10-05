package ar.edu.utn.frc.tup.p4.administration.controllers.llm.model;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmModelService;
import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller exposing the ADMIN model and activation screen by delegating to the
 * LLM service (T07) through the outbound client. No local tables or domain logic.
 */
@Tag(name = "LLM Models", description = "Administrative management of deployed and active evaluator LLM models (HU04 / HU05, ADMIN only)")
@RestController
@RequestMapping("${app.api.private-path:/api/backoffice}/llm")
@RequiredArgsConstructor
public class LlmModelController {

    /** OpenAPI HTTP 200 OK status code. */
    private static final String HTTP_OK = "200";

    /** OpenAPI HTTP 201 Created status code. */
    private static final String HTTP_CREATED = "201";

    /** OpenAPI HTTP 204 No Content status code. */
    private static final String HTTP_NO_CONTENT = "204";

    /** OpenAPI HTTP 400 Bad Request status code. */
    private static final String HTTP_BAD_REQUEST = "400";

    /** OpenAPI HTTP 403 Forbidden status code. */
    private static final String HTTP_FORBIDDEN = "403";

    /** OpenAPI HTTP 404 Not Found status code. */
    private static final String HTTP_NOT_FOUND = "404";

    /** OpenAPI HTTP 409 Conflict status code. */
    private static final String HTTP_CONFLICT = "409";

    /** OpenAPI HTTP 500 Internal Server Error status code. */
    private static final String HTTP_SERVER_ERROR = "500";

    /** OpenAPI HTTP 503 Service Unavailable status code. */
    private static final String HTTP_SERVICE_UNAVAILABLE = "503";

    /** OpenAPI description for forbidden response. */
    private static final String FORBIDDEN_DESC = "Forbidden: insufficient permissions";

    /** OpenAPI description for not found response. */
    private static final String NOT_FOUND_DESC = "Model not found";

    /** OpenAPI description for internal server error response. */
    private static final String SERVER_ERROR_DESC = "Internal server error";

    /** OpenAPI description for upstream service unavailable response. */
    private static final String UPSTREAM_UNAVAILABLE_DESC = "Upstream LLM service unavailable";

    /** Application service of the model facade. */
    private final LlmModelService modelService;

    /**
     * Lists the deployed evaluator models.
     *
     * @return the model list.
     */
    @Operation(summary = "List evaluator models",
            description = "Lists all deployed evaluator models on the upstream LLM service. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_OK, description = "List of deployed evaluator models",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = LlmModelDto.class)))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping("/models")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<List<LlmModelDto>> listModels() {
        return ResponseEntity.ok(modelService.getModels());
    }

    /**
     * Returns the evaluator model currently active, if any.
     *
     * @return the active model, or 204 No Content when none is active: having no
     *         active model is a valid state, not an error.
     */
    @Operation(summary = "Get active evaluator model",
            description = "Retrieves the currently active evaluator model, or 204 No Content if none is active. "
                    + "Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_OK, description = "Active evaluator model",
                    content = @Content(schema = @Schema(implementation = LlmModelDto.class))),
            @ApiResponse(responseCode = HTTP_NO_CONTENT, description = "No model is currently active"),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping("/models/active")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<LlmModelDto> getActiveModel() {
        return modelService.getActiveModel()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /**
     * Deploys a new evaluator model using a provider credential.
     *
     * @param request the deployment request.
     * @return 201 with the deployed model; no Location header because this facade
     *         exposes no GET by id.
     */
    @Operation(summary = "Deploy evaluator model",
            description = "Deploys a new evaluator model using a credential. Starts in PENDING_REVIEW. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_CREATED, description = "Model deployed successfully",
                    content = @Content(schema = @Schema(implementation = LlmModelDto.class))),
            @ApiResponse(responseCode = HTTP_BAD_REQUEST, description = "Bad request: validation error or invalid parameter range",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_NOT_FOUND, description = "Credential not found",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_CONFLICT, description = "Conflict: model deployment conflict",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/models")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<LlmModelDto> deployModel(@Valid @RequestBody DeployModelRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(modelService.deployModel(request));
    }

    /**
     * Activates an evaluator model.
     *
     * @param id the model id.
     * @return the activated model.
     */
    @Operation(summary = "Activate evaluator model",
            description = "Activates a deployed evaluator model. Model must be APPROVED. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_OK, description = "Model activated successfully",
                    content = @Content(schema = @Schema(implementation = LlmModelDto.class))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_NOT_FOUND, description = NOT_FOUND_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_CONFLICT, description = "Conflict: model cannot be activated (not approved)",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/models/{id}/activate")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<LlmModelDto> activateModel(
            @Parameter(description = "Model identifier UUID") @PathVariable("id") UUID id) {
        return ResponseEntity.ok(modelService.activateModel(id));
    }

    /**
     * Deletes an evaluator model.
     *
     * @param id the model id.
     * @return 204 No Content.
     */
    @Operation(summary = "Delete evaluator model",
            description = "Deletes a deployed evaluator model. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_NO_CONTENT, description = "Model deleted successfully"),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_NOT_FOUND, description = NOT_FOUND_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @DeleteMapping("/models/{id}")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<Void> deleteModel(
            @Parameter(description = "Model identifier UUID") @PathVariable("id") UUID id) {
        modelService.deleteModel(id);
        return ResponseEntity.noContent().build();
    }
}
