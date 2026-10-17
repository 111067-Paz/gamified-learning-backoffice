package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Setup URL of the GitHub App. The route is public only as transport: the
 * request carries no Gateway identity, so the state is the whole authorization.
 * Nothing here logs the query string, which holds the state.
 */
@RestController
@RequestMapping("${app.api.public-path:/api/backoffice/public}/git-integrations/github/callback")
@RequiredArgsConstructor
@Tag(name = "Git integrations", description = "Global GitHub App integration for Practicos templates")
public class GitIntegrationCallbackController {

    /** Result reported to the frontend after a valid callback. */
    private static final String RESULT_SUCCESS = "success";

    /** Use case port. */
    private final GitIntegrationService gitIntegrationService;

    /** Non-secret settings. */
    private final GitIntegrationProperties properties;

    /**
     * Completes the installation and sends the administrator back to the frontend.
     * @param installationId installation id sent by GitHub
     * @param setupAction action reported by GitHub (install, update); informational
     * @param state state of the authorization URL
     * @return a redirect to the frontend with a safe result, or 200 when
     *     no return URL is configured
     */
    @Operation(summary = "GitHub App setup callback",
            description = "Public transport; authorized only by the single-use state. "
                    + "400 on missing or non-numeric parameters, 409 on an invalid, expired or used state.")
    @GetMapping
    public ResponseEntity<Void> callback(
            @RequestParam("installation_id") String installationId,
            @RequestParam(value = "setup_action", required = false) String setupAction,
            @RequestParam("state") String state) {
        gitIntegrationService.completeInstallation(installationId, state);
        String returnUrl = properties.getFrontendReturnUrl();
        if (!StringUtils.hasText(returnUrl)) {
            return ResponseEntity.ok().build();
        }
        String location = UriComponentsBuilder.fromUriString(returnUrl)
                .queryParam("result", RESULT_SUCCESS)
                .build()
                .toUriString();
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, location).build();
    }
}
