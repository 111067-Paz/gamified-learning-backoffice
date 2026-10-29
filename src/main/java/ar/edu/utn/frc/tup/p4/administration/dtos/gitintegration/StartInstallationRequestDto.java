package ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Legacy request to start the installation of the GitHub App.
 *
 * @deprecated the organization is no longer accepted from the browser; it comes
 *             from the verified installation response. The body is optional and
 *             ignored, so this DTO carries no validation and is kept only for
 *             wire compatibility.
 */
@Deprecated(since = "2026-10-24", forRemoval = false)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StartInstallationRequestDto {

    /** Organization the administrator wants to link; ignored as a source of authority. */
    private String organization;
}
