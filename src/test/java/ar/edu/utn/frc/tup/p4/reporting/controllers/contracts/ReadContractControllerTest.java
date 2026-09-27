package ar.edu.utn.frc.tup.p4.reporting.controllers.contracts;

import ar.edu.utn.frc.tup.p4.reporting.dtos.contracts.FreshnessStatus;
import ar.edu.utn.frc.tup.p4.reporting.dtos.contracts.ReadContractResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.contracts.ContractMechanism;
import ar.edu.utn.frc.tup.p4.reporting.entities.contracts.ContractStatus;
import ar.edu.utn.frc.tup.p4.reporting.services.contracts.ReadContractService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the HTTP mapping of ReadContractController: path and the JSON field
 * names the frontend reads. Roles are covered in ReadContractControllerSecurityTest.
 */
@ExtendWith(MockitoExtension.class)
class ReadContractControllerTest {

    @Mock
    private ReadContractService readContractService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ReadContractController(readContractService)).build();
    }

    @Test
    @DisplayName("GET /contracts returns a plain array with the fields the frontend reads")
    void findAll_returnsPlainArrayWithFrontendFields() throws Exception {
        // GIVEN
        when(readContractService.findAll()).thenReturn(List.of(ReadContractResponseDto.builder()
                .sourceTeam("T03").sourceName("Desafios").topic("challenges.results")
                .mechanism(ContractMechanism.KAFKA).eventTypes(List.of("CHALLENGE_COMPLETED"))
                .contractStatus(ContractStatus.AGREED).contractVersion("v1")
                .freshness(FreshnessStatus.FRESH).eventsProcessed(10).duplicatesDiscarded(2).deadLettered(1)
                .minutesSinceLastEvent(3L).thresholdMinutes(15).build()));

        // WHEN / THEN
        mockMvc.perform(get("/api/reports/contracts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sourceTeam").value("T03"))
                .andExpect(jsonPath("$[0].sourceName").value("Desafios"))
                .andExpect(jsonPath("$[0].topic").value("challenges.results"))
                .andExpect(jsonPath("$[0].mechanism").value("KAFKA"))
                .andExpect(jsonPath("$[0].eventTypes[0]").value("CHALLENGE_COMPLETED"))
                .andExpect(jsonPath("$[0].contractStatus").value("AGREED"))
                .andExpect(jsonPath("$[0].contractVersion").value("v1"))
                .andExpect(jsonPath("$[0].freshness").value("FRESH"))
                .andExpect(jsonPath("$[0].eventsProcessed").value(10))
                .andExpect(jsonPath("$[0].duplicatesDiscarded").value(2))
                .andExpect(jsonPath("$[0].deadLettered").value(1))
                .andExpect(jsonPath("$[0].minutesSinceLastEvent").value(3))
                .andExpect(jsonPath("$[0].thresholdMinutes").value(15));
    }

    @Test
    @DisplayName("GET /contracts with an empty registry returns an empty array")
    void findAll_emptyRegistry_returnsEmptyArray() throws Exception {
        // GIVEN
        when(readContractService.findAll()).thenReturn(List.of());

        // WHEN / THEN
        mockMvc.perform(get("/api/reports/contracts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }
}
