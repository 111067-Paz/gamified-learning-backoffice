package ar.edu.utn.frc.tup.p4.administration.controllers.llm.provider;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.CreateProviderCredentialRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.DiscoveredModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelResponseDto;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderService;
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
import java.net.URI;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
 * Controller exposing administrative management endpoints for LLM providers
 * and credentials by delegating to the upstream LLM service.
 */
@Tag(name = "LLM Providers", description = "Administrative management of LLM providers and credentials (HU04, ADMIN only)")
@RestController
@RequestMapping("${app.api.private-path:/api/backoffice}/llm")
@RequiredArgsConstructor
public class LlmProviderController {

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
    private static final String NOT_FOUND_DESC = "Credential not found";

    /** OpenAPI description for internal server error response. */
    private static final String SERVER_ERROR_DESC = "Internal server error";

    /** OpenAPI description for upstream service unavailable response. */
    private static final String UPSTREAM_UNAVAILABLE_DESC = "Upstream LLM service unavailable";

    /**
     * Application service for LLM providers.
     */
    private final LlmProviderService providerService;

    /**
     * Lists all supported LLM providers.
     *
     * @return list of provider summaries
     */
    @Operation(summary = "List supported LLM providers",
            description = "Retrieves the catalog of supported LLM providers from the upstream service. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_OK, description = "List of supported providers",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = ProviderSummaryDto.class)))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping("/providers")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<List<ProviderSummaryDto>> listProviders() {
        List<ProviderSummaryDto> providers = providerService.getProviders();
        return ResponseEntity.ok(providers);
    }

    /**
     * Lists all registered provider credentials without secret values.
     *
     * @return list of credential summaries
     */
    @Operation(summary = "List provider credentials",
            description = "Lists registered provider credentials without exposing secrets. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_OK, description = "List of registered provider credentials",
                    content = @Content(array = @ArraySchema(schema =
                            @Schema(implementation = ProviderCredentialSummaryDto.class)))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @GetMapping("/provider-credentials")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<List<ProviderCredentialSummaryDto>> listCredentials() {
        List<ProviderCredentialSummaryDto> credentials = providerService.getCredentials();
        return ResponseEntity.ok(credentials);
    }

    /**
     * Registers a new provider credential on the upstream LLM service.
     *
     * @param request configuration and secrets
     * @return created credential summary
     */
    @Operation(summary = "Create provider credential",
            description = "Registers a new provider credential on the upstream LLM service. "
                    + "Secrets are write-only. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_CREATED, description = "Credential registered successfully",
                    content = @Content(schema = @Schema(implementation = ProviderCredentialSummaryDto.class))),
            @ApiResponse(responseCode = HTTP_BAD_REQUEST, description = "Bad request: invalid payload or missing fields",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_CONFLICT,
                    description = "Conflict: credential already exists or conflicting provider state",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/provider-credentials")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<ProviderCredentialSummaryDto> createCredential(
            @Valid @RequestBody CreateProviderCredentialRequestDto request) {
        ProviderCredentialSummaryDto created = providerService.createCredential(request);
        URI location = URI.create("/api/backoffice/llm/provider-credentials/" + created.getCredentialId());
        return ResponseEntity.created(location).body(created);
    }

    /**
     * Disables a provider credential.
     *
     * @param credentialId identifier of the credential to disable
     * @return 204 No Content
     */
    @Operation(summary = "Disable provider credential",
            description = "Disables and revokes a registered provider credential. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_NO_CONTENT, description = "Credential disabled successfully"),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_NOT_FOUND, description = NOT_FOUND_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @DeleteMapping("/provider-credentials/{credentialId}")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<Void> disableCredential(
            @Parameter(description = "Credential identifier UUID") @PathVariable UUID credentialId) {
        providerService.disableCredential(credentialId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Discovers models available for an active credential.
     *
     * @param credentialId identifier of the credential
     * @return list of discovered models
     */
    @Operation(summary = "Discover models for credential",
            description = "Discovers models available on the provider using the specified credential. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_OK, description = "List of discovered models",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = DiscoveredModelDto.class)))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_NOT_FOUND, description = NOT_FOUND_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/provider-credentials/{credentialId}/discover-models")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<List<DiscoveredModelDto>> discoverModels(
            @Parameter(description = "Credential identifier UUID") @PathVariable UUID credentialId) {
        List<DiscoveredModelDto> models = providerService.discoverModels(credentialId);
        return ResponseEntity.ok(models);
    }

    /**
     * Tests connectivity for a model using a credential.
     *
     * @param credentialId identifier of the credential
     * @param request      test parameters
     * @return connectivity test outcome
     */
    @Operation(summary = "Test model connectivity",
            description = "Tests connectivity and latency for a model through a credential. Role: ADMIN only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = HTTP_OK, description = "Connectivity test result",
                    content = @Content(schema = @Schema(implementation = TestModelResponseDto.class))),
            @ApiResponse(responseCode = HTTP_BAD_REQUEST, description = "Bad request: invalid test parameters",
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_FORBIDDEN, description = FORBIDDEN_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_NOT_FOUND, description = NOT_FOUND_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVER_ERROR, description = SERVER_ERROR_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class))),
            @ApiResponse(responseCode = HTTP_SERVICE_UNAVAILABLE, description = UPSTREAM_UNAVAILABLE_DESC,
                    content = @Content(schema = @Schema(implementation = ErrorApi.class)))
    })
    @PostMapping("/provider-credentials/{credentialId}/test-model")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<TestModelResponseDto> testModel(
            @Parameter(description = "Credential identifier UUID") @PathVariable UUID credentialId,
            @Valid @RequestBody TestModelRequestDto request) {
        TestModelResponseDto response = providerService.testModel(credentialId, request);
        return ResponseEntity.ok(response);
    }
}
