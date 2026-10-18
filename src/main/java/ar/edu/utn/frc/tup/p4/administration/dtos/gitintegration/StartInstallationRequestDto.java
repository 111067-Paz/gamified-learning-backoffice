package ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration;

import ar.edu.utn.frc.tup.p4.administration.entities.GitIntegration;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request to start the installation of the GitHub App.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StartInstallationRequestDto {

    /** GitHub organization names: letters, digits and inner hyphens. */
    public static final String ORGANIZATION_PATTERN = "^[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?$";

    /** Organization the administrator wants to link. */
    @NotBlank(message = "organization is required")
    @Size(max = GitIntegration.ORGANIZATION_MAX_LENGTH, message = "organization is too long")
    @Pattern(regexp = ORGANIZATION_PATTERN, message = "organization has an invalid format")
    private String organization;
}
