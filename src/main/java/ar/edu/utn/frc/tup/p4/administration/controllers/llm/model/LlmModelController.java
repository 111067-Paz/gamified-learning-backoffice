package ar.edu.utn.frc.tup.p4.administration.controllers.llm.model;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmModelService;
import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import jakarta.validation.Valid;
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

import java.util.List;
import java.util.UUID;

/**
 * Controller exposing the ADMIN model and activation screen by delegating to the
 * LLM service (T07) through the outbound client. No local tables or domain logic.
 */
@RestController
@RequestMapping("${app.api.private-path:/api/backoffice}/llm")
@RequiredArgsConstructor
public class LlmModelController {

    /** Application service of the model facade. */
    private final LlmModelService modelService;

    /**
     * Lists the deployed evaluator models.
     *
     * @return the model list.
     */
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
    @PostMapping("/models/{id}/activate")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<LlmModelDto> activateModel(@PathVariable("id") UUID id) {
        return ResponseEntity.ok(modelService.activateModel(id));
    }

    /**
     * Deletes an evaluator model.
     *
     * @param id the model id.
     * @return 204 No Content.
     */
    @DeleteMapping("/models/{id}")
    @PreAuthorize(SecurityExpressions.ADMIN)
    public ResponseEntity<Void> deleteModel(@PathVariable("id") UUID id) {
        modelService.deleteModel(id);
        return ResponseEntity.noContent().build();
    }
}
