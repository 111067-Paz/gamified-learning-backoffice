package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationRequestDto;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Documents the optional legacy body of the installation start endpoint.
 * It only feeds OpenAPI: the controller does not bind the body, so its
 * organization can never become authoritative.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@RequestBody(required = false,
        description = "Optional and ignored. Absent, {}, or a legacy organization are all accepted; "
                + "the canonical organization comes only from the verified installation.",
        content = @Content(schema = @Schema(implementation = StartInstallationRequestDto.class)))
public @interface LegacyGitInstallationBody {
}
