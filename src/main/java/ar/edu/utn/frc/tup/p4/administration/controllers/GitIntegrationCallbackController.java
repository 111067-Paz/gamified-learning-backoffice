package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.exceptions.GitInstallationVerificationException;
import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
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
 * The browser always lands on a Backoffice result page with a safe code; the
 * state, the installation id and any internal detail never travel back, and the
 * query string is never logged.
 */
@RestController
@RequestMapping("${app.api.public-path:/api/backoffice/public}/git-integrations/github/callback")
@RequiredArgsConstructor
@Tag(name = "Git integrations", description = "Global GitHub App integration for Practicos templates")
public class GitIntegrationCallbackController {

    /** Result code: the installation was linked. */
    public static final String RESULT_COMPLETED = "installation_completed";

    /** Result code: the state is invalid, expired or already used. */
    public static final String RESULT_INVALID_STATE = "invalid_or_expired_state";

    /** Result code: GitHub came back without an installation. */
    public static final String RESULT_CANCELLED = "installation_cancelled";

    /** Result code: the installation could not be saved. */
    public static final String RESULT_FAILED = "installation_failed";

    /** Logger; it only receives the type of a failure, never its message. */
    private static final Logger LOG = LoggerFactory.getLogger(GitIntegrationCallbackController.class);

    /** Use case port. */
    private final GitIntegrationService gitIntegrationService;

    /** Non-secret settings. */
    private final GitIntegrationProperties properties;

    /**
     * Completes the installation and sends the administrator to the frontend.
     * @param installationId installation id from GitHub; absent if cancelled
     * @param setupAction action reported by GitHub; informational
     * @param state state of the authorization URL
     * @return a redirect with a result code, or 204/200/400/409 without a return URL
     */
    @Operation(summary = "GitHub App setup callback",
            description = "Public transport; authorized only by the single-use state. "
                    + "Redirects to the frontend with result=installation_completed, "
                    + "invalid_or_expired_state, installation_cancelled or installation_failed. "
                    + "Without a return URL it answers 204 for a cancellation, 200 for a completed "
                    + "installation, 400 for an invalid installation id or 409 for a state.")
    @GetMapping
    public ResponseEntity<Void> callback(
            @RequestParam(value = "installation_id", required = false) String installationId,
            @RequestParam(value = "setup_action", required = false) String setupAction,
            @RequestParam("state") String state) {
        String returnUrl = properties.getFrontendReturnUrl();
        if (!StringUtils.hasText(returnUrl)) {
            return completeWithoutRedirect(installationId, state);
        }
        String location = UriComponentsBuilder.fromUriString(returnUrl)
                .queryParam("result", resolveResult(installationId, state))
                .build()
                .toUriString();
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, location).build();
    }

    private String resolveResult(String installationId, String state) {
        try {
            if (!StringUtils.hasText(installationId)) {
                gitIntegrationService.cancelInstallation(state);
                return RESULT_CANCELLED;
            }
            gitIntegrationService.completeInstallation(installationId, state);
            return RESULT_COMPLETED;
        } catch (BusinessConflictException invalidState) {
            return RESULT_INVALID_STATE;
        } catch (GitInstallationVerificationException verificationFailure) {
            return RESULT_FAILED;
        } catch (DataAccessException storageFailure) {
            LOG.error("Git installation callback could not be saved: {}", storageFailure.getClass().getSimpleName());
            return RESULT_FAILED;
        }
    }

    private ResponseEntity<Void> completeWithoutRedirect(String installationId, String state) {
        if (!StringUtils.hasText(installationId)) {
            gitIntegrationService.cancelInstallation(state);
            return ResponseEntity.noContent().build();
        }
        gitIntegrationService.completeInstallation(installationId, state);
        return ResponseEntity.ok().build();
    }
}
