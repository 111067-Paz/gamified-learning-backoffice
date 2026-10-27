package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.StartInstallationRequestDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestHeader;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Freezes the OpenAPI documentation of the optional legacy installation body without
 * restoring its runtime binding.
 */
@Tag("unit")
@DisplayName("OpenAPI contract for GitIntegrationController")
class GitIntegrationOpenApiContractTest {

    /** Endpoint that starts the installation. */
    private static final Method START_INSTALLATION = startInstallationMethod();

    /** Public GitHub setup callback. */
    private static final Method CALLBACK = callbackMethod();

    private static Method startInstallationMethod() {
        try {
            return GitIntegrationController.class.getMethod("startInstallation", String.class);
        } catch (NoSuchMethodException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Method callbackMethod() {
        try {
            return GitIntegrationCallbackController.class.getMethod("callback",
                    String.class, String.class, String.class);
        } catch (NoSuchMethodException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    @DisplayName("callback documents the 302 forward to the course callback")
    void callback_documentsCourseForward() {
        // GIVEN the operation declared on the callback
        // WHEN the Swagger annotation is resolved the same way springdoc does
        Operation operation = AnnotatedElementUtils.findMergedAnnotation(CALLBACK, Operation.class);

        // THEN the dispatch to the other service is documented without changing the public contract
        assertThat(operation).isNotNull();
        assertThat(operation.description()).contains("another service", "302", "course callback",
                "state", "installation_id", "setup_action");
    }

    @Test
    @DisplayName("startInstallation documents the optional legacy body as ignored")
    void startInstallation_documentsOptionalIgnoredLegacyBody() throws NoSuchFieldException {
        // GIVEN the composed annotation declared on the endpoint
        // WHEN the Swagger annotations are resolved the same way springdoc does
        RequestBody body = AnnotatedElementUtils.findMergedAnnotation(START_INSTALLATION, RequestBody.class);
        Operation operation = AnnotatedElementUtils.findMergedAnnotation(START_INSTALLATION, Operation.class);

        // THEN the body is optional, documents the deprecated organization and is never authoritative
        assertThat(START_INSTALLATION.isAnnotationPresent(LegacyGitInstallationBody.class)).isTrue();
        assertThat(operation).isNotNull();
        assertThat(operation.description()).contains("optional", "absent", "{}", "legacy", "verified installation");
        assertThat(body).isNotNull();
        assertThat(body.required()).isFalse();
        assertThat(body.description()).contains("Optional", "ignored", "organization");
        assertThat(body.content()).hasSize(1);
        assertThat(body.content()[0].schema().implementation()).isEqualTo(StartInstallationRequestDto.class);
        assertThat(StartInstallationRequestDto.class.getDeclaredField("organization").getType())
                .isEqualTo(String.class);
    }

    @Test
    @DisplayName("startInstallation keeps the body out of runtime binding")
    void startInstallation_doesNotBindTheBody() {
        // GIVEN the endpoint signature
        Parameter[] parameters = START_INSTALLATION.getParameters();

        // WHEN / THEN only the Gateway actor header reaches the controller, never a request body
        assertThat(parameters).hasSize(1);
        assertThat(START_INSTALLATION.getParameterTypes()).containsExactly(String.class);
        assertThat(parameters[0].isAnnotationPresent(RequestHeader.class)).isTrue();
        assertThat(Arrays.stream(parameters[0].getAnnotations())
                .map(annotation -> annotation.annotationType().getName()))
                .doesNotContain("org.springframework.web.bind.annotation.RequestBody");
    }
}
