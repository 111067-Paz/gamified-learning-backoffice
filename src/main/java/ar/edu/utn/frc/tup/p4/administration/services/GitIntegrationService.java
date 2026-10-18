package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.GitIntegrationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.ResolvedGitIntegrationDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationResponseDto;

/**
 * Use cases of the global Git integration used by Practicos to create template
 * repositories (issue #199). No secret is stored or returned by any of them.
 */
public interface GitIntegrationService {

    /**
     * Starts an installation flow for the global repository.
     * @param request organization the administrator wants to link
     * @param actorId administrator that starts the flow
     * @return the authorization URL and the instant the flow expires
     */
    StartInstallationResponseDto startInstallation(StartInstallationRequestDto request, String actorId);

    /**
     * Completes the installation received from the GitHub callback. The state is
     * the only authorization: an unknown, expired or used state changes nothing.
     * @param installationId installation id sent by GitHub, as received
     * @param state plain state of the authorization URL
     */
    void completeInstallation(String installationId, String state);

    /**
     * Cancels an installation flow and invalidates its single-use state.
     * @param state plain state of the authorization URL
     */
    void cancelInstallation(String state);

    /**
     * Reads the administrative view of the integration.
     * @return the current configuration
     */
    GitIntegrationResponseDto find();

    /**
     * Enables or disables the integration, once per Idempotency-Key.
     * @param enabled new value of the switch
     * @param idempotencyKey key of the request
     * @param actorId administrator that makes the change
     * @return the resulting configuration
     */
    GitIntegrationResponseDto updateEnabled(boolean enabled, String idempotencyKey, String actorId);

    /**
     * Resolves the integration for Practicos.
     * @return the technical view, only when the integration is active and enabled
     */
    ResolvedGitIntegrationDto resolve();
}
