package ar.edu.utn.frc.tup.p4.configs;

import testsupport.SecuredTestController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests of the Gateway security edge (US-03 T5): exercises the
 * real Spring context (GatewayAuthenticationFilter, SecurityConfig,
 * ErrorApiSecurityHandler, GlobalExceptionHandler) end to end through HTTP
 * headers, instead of unit-testing each piece in isolation.
 *
 * <p>No production controller with role-based {@code @PreAuthorize} exists
 * yet, so {@link SecuredTestController} stands in for one via
 * {@code @Import}. No {@code app.security.gateway.shared-secret} is set
 * here (matches the current default): see
 * {@link GatewayTrustIntegrationTest} for the origin-verification path.</p>
 */
@SpringBootTest
@Import(SecuredTestController.class)
class GatewaySecurityIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @BeforeEach
    void setUpMockMvc() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(this.webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    @Test
    @DisplayName("A public endpoint is reachable without any Gateway headers")
    void ping_withoutHeaders_returns200() throws Exception {
        mockMvc.perform(get("/ping")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("A protected endpoint without identity headers is rejected as unauthenticated")
    void adminOnly_withoutHeaders_returns401WithErrorApi() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_ONLY_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    @DisplayName("A valid ADMIN identity reaches an ADMIN-only endpoint")
    void adminOnly_withAdminRole_returns200() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_ONLY_PATH)
                        .header("X-Principal-Type", "user")
                        .header("X-User-Id", "usr-admin-1")
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A PROFESOR identity is rejected from an ADMIN-only endpoint with ErrorApi 403")
    void adminOnly_withProfesorRole_returns403WithErrorApi() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_ONLY_PATH)
                        .header("X-Principal-Type", "user")
                        .header("X-User-Id", "usr-profesor-1")
                        .header("X-User-Roles", "PROFESOR"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    @DisplayName("A PROFESOR identity reaches an ADMIN-or-PROFESOR endpoint")
    void adminOrProfesor_withProfesorRole_returns200() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_OR_PROFESOR_PATH)
                        .header("X-Principal-Type", "user")
                        .header("X-User-Id", "usr-profesor-1")
                        .header("X-User-Roles", "PROFESOR"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("An ALUMNO identity is rejected from an ADMIN-or-PROFESOR endpoint")
    void adminOrProfesor_withAlumnoRole_returns403() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_OR_PROFESOR_PATH)
                        .header("X-Principal-Type", "user")
                        .header("X-User-Id", "usr-alumno-1")
                        .header("X-User-Roles", "ALUMNO"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A role outside the closed contract with T01 is discarded, leaving no valid identity")
    void adminOnly_withUnrecognizedRole_returns401() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_ONLY_PATH)
                        .header("X-Principal-Type", "user")
                        .header("X-User-Id", "usr-1")
                        .header("X-User-Roles", "SUPERUSER"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A user identity mixing a valid and an unrecognized role keeps the valid one")
    void adminOnly_withMixedRoles_keepsTheAllowedRole() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_ONLY_PATH)
                        .header("X-Principal-Type", "user")
                        .header("X-User-Id", "usr-admin-2")
                        .header("X-User-Roles", "SUPERUSER,ADMIN"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A service principal with the allowed scope reaches the scope-protected endpoint")
    void serviceScope_withAllowedScope_returns200() throws Exception {
        mockMvc.perform(get(SecuredTestController.SERVICE_SCOPE_PATH)
                        .header("X-Principal-Type", "service")
                        .header("X-Service-Id", "svc-reports")
                        .header("X-Service-Scopes", "READ_PARAMS"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A service principal without the required scope is rejected")
    void serviceScope_withoutAllowedScope_returns403() throws Exception {
        mockMvc.perform(get(SecuredTestController.SERVICE_SCOPE_PATH)
                        .header("X-Principal-Type", "service")
                        .header("X-Service-Id", "svc-reports")
                        .header("X-Service-Scopes", "WRITE_EVERYTHING"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("An unknown principal type is treated as unauthenticated")
    void adminOnly_withUnknownPrincipalType_returns401() throws Exception {
        mockMvc.perform(get(SecuredTestController.ADMIN_ONLY_PATH)
                        .header("X-Principal-Type", "robot")
                        .header("X-User-Id", "usr-1")
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isUnauthorized());
    }
}
