package ar.edu.utn.frc.tup.p4.administration.controllers.llm.provider;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.CreateProviderCredentialRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.DiscoveredModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelResponseDto;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderService;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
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
@RestController
@RequestMapping("${app.api.private-path:/api/backoffice}/llm")
@RequiredArgsConstructor
public class LlmProviderController {

    /**
     * Application service for LLM providers.
     */
    private final LlmProviderService providerService;

    /**
     * Lists all supported LLM providers.
     *
     * @return list of provider summaries
     */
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
    @DeleteMapping("/provider-credentials/{credentialId}")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<Void> disableCredential(@PathVariable UUID credentialId) {
        providerService.disableCredential(credentialId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Discovers models available for an active credential.
     *
     * @param credentialId identifier of the credential
     * @return list of discovered models
     */
    @PostMapping("/provider-credentials/{credentialId}/discover-models")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<List<DiscoveredModelDto>> discoverModels(@PathVariable UUID credentialId) {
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
    @PostMapping("/provider-credentials/{credentialId}/test-model")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<TestModelResponseDto> testModel(
            @PathVariable UUID credentialId,
            @Valid @RequestBody TestModelRequestDto request) {
        TestModelResponseDto response = providerService.testModel(credentialId, request);
        return ResponseEntity.ok(response);
    }
}
