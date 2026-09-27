package ar.edu.utn.frc.tup.p4.administration.controllers.llm.model;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.model.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.model.LlmModelStatus;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmModelService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests the role rules of LlmModelController (@PreAuthorize ADMIN) over a minimal
 * context with method security enabled only for the test.
 */
@SpringJUnitConfig(LlmModelControllerSecurityTest.TestConfig.class)
class LlmModelControllerSecurityTest {

    /**
     * Minimal context: method security, the controller and a mocked use case.
     */
    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        /**
         * Mocked model service.
         *
         * @return the mock.
         */
        @Bean
        public LlmModelService modelService() {
            return Mockito.mock(LlmModelService.class);
        }

        /**
         * Controller under test.
         *
         * @param modelService the mocked service.
         * @return the controller.
         */
        @Bean
        public LlmModelController llmModelController(LlmModelService modelService) {
            return new LlmModelController(modelService);
        }
    }

    /**
     * Controller proxied with method security.
     */
    @Autowired
    private LlmModelController controller;

    /**
     * Mocked model service.
     */
    @Autowired
    private LlmModelService modelService;

    /**
     * Resets the mock before each test.
     */
    @BeforeEach
    void resetMock() {
        Mockito.reset(modelService);
    }

    /**
     * Clears the security context after each test.
     */
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /**
     * Helper to authenticate the current thread with a single role.
     *
     * @param role the role name, e.g. ADMIN.
     */
    private void authenticateAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "usr-1", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /**
     * ADMIN can list the models.
     */
    @Test
    @DisplayName("listModels delegates to the service when the role is ADMIN")
    void listModels_adminRole_delegatesToTheService() {
        // GIVEN
        authenticateAs("ADMIN");
        when(modelService.getModels()).thenReturn(List.of());

        // WHEN
        List<LlmModelDto> result = controller.listModels().getBody();

        // THEN
        assertEquals(List.of(), result);
        verify(modelService).getModels();
    }

    /**
     * PROFESSOR cannot list the models.
     */
    @Test
    @DisplayName("listModels throws AccessDenied and never calls the service for PROFESSOR")
    void listModels_professorRole_throwsAccessDenied() {
        // GIVEN
        authenticateAs("PROFESSOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.listModels());
        verifyNoInteractions(modelService);
    }

    /**
     * ADMIN can read the active model.
     */
    @Test
    @DisplayName("getActiveModel delegates to the service when the role is ADMIN")
    void getActiveModel_adminRole_delegatesToTheService() {
        // GIVEN
        authenticateAs("ADMIN");
        LlmModelDto active = LlmModelDto.builder().id(UUID.randomUUID()).status(LlmModelStatus.ACTIVE).build();
        when(modelService.getActiveModel()).thenReturn(Optional.of(active));

        // WHEN
        LlmModelDto result = controller.getActiveModel().getBody();

        // THEN
        assertEquals(active, result);
        verify(modelService).getActiveModel();
    }

    /**
     * ADMIN can deploy a model.
     */
    @Test
    @DisplayName("deployModel delegates to the service when the role is ADMIN")
    void deployModel_adminRole_delegatesToTheService() {
        // GIVEN
        authenticateAs("ADMIN");
        DeployModelRequestDto request = DeployModelRequestDto.builder()
                .credentialId(UUID.randomUUID())
                .modelName("claude-sonnet")
                .modelVersion("2026-06")
                .function(LlmFunction.EVALUATOR)
                .temperature(new BigDecimal("0.20"))
                .maxTokens(800)
                .build();
        LlmModelDto created = LlmModelDto.builder().id(UUID.randomUUID()).modelName("claude-sonnet").build();
        when(modelService.deployModel(any(DeployModelRequestDto.class))).thenReturn(created);

        // WHEN
        LlmModelDto result = controller.deployModel(request).getBody();

        // THEN
        assertEquals(created, result);
        verify(modelService).deployModel(request);
    }

    /**
     * ADMIN can activate a model.
     */
    @Test
    @DisplayName("activateModel delegates to the service when the role is ADMIN")
    void activateModel_adminRole_delegatesToTheService() {
        // GIVEN
        authenticateAs("ADMIN");
        UUID id = UUID.randomUUID();
        LlmModelDto activated = LlmModelDto.builder().id(id).status(LlmModelStatus.ACTIVE).build();
        when(modelService.activateModel(eq(id))).thenReturn(activated);

        // WHEN
        LlmModelDto result = controller.activateModel(id).getBody();

        // THEN
        assertEquals(activated, result);
        verify(modelService).activateModel(id);
    }

    /**
     * PROFESSOR cannot activate a model.
     */
    @Test
    @DisplayName("activateModel throws AccessDenied and never calls the service for PROFESSOR")
    void activateModel_professorRole_throwsAccessDenied() {
        // GIVEN
        authenticateAs("PROFESSOR");

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> controller.activateModel(UUID.randomUUID()));
        verifyNoInteractions(modelService);
    }

    /**
     * ADMIN can delete a model.
     */
    @Test
    @DisplayName("deleteModel delegates to the service when the role is ADMIN")
    void deleteModel_adminRole_delegatesToTheService() {
        // GIVEN
        authenticateAs("ADMIN");
        UUID id = UUID.randomUUID();

        // WHEN
        controller.deleteModel(id);

        // THEN
        verify(modelService).deleteModel(id);
    }
}
