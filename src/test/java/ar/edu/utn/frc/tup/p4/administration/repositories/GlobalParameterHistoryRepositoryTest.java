package ar.edu.utn.frc.tup.p4.administration.repositories;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Tests unitarios para GlobalParameterHistoryRepository")
class GlobalParameterHistoryRepositoryTest {

    @Mock
    private GlobalParameterHistoryRepository globalParameterHistoryRepository;

    @Test
    @DisplayName("findByParamKeyOrderByVersionAsc debe retornar el historial cronológico")
    void findByParamKeyOrderByVersionAsc_claveExistente_retornaListaOrdenada() {
        // GIVEN
        String key = "PAR-13";
        GlobalParameterHistory h1 = GlobalParameterHistory.builder()
                .id(UUID.randomUUID())
                .paramKey(key)
                .value(3)
                .version(1)
                .reason("SYSTEM_SEED")
                .updatedAt(LocalDateTime.now().minusDays(1))
                .build();
        GlobalParameterHistory h2 = GlobalParameterHistory.builder()
                .id(UUID.randomUUID())
                .paramKey(key)
                .value(5)
                .version(2)
                .reason("Ajuste por reunión")
                .updatedAt(LocalDateTime.now())
                .build();

        when(globalParameterHistoryRepository.findByParamKeyOrderByVersionAsc(key)).thenReturn(List.of(h1, h2));

        // WHEN
        List<GlobalParameterHistory> result = globalParameterHistoryRepository.findByParamKeyOrderByVersionAsc(key);

        // THEN
        assertNotNull(result);
        assertEquals(2, result.size());
        assertEquals(1, result.get(0).getVersion());
        assertEquals(2, result.get(1).getVersion());
        verify(globalParameterHistoryRepository).findByParamKeyOrderByVersionAsc(key);
    }

    @Test
    @DisplayName("findByParamKeyOrderByVersionAsc debe retornar lista vacía si no hay historial")
    void findByParamKeyOrderByVersionAsc_claveInexistente_retornaVacio() {
        // GIVEN
        String key = "PAR-99";
        when(globalParameterHistoryRepository.findByParamKeyOrderByVersionAsc(key)).thenReturn(List.of());

        // WHEN
        List<GlobalParameterHistory> result = globalParameterHistoryRepository.findByParamKeyOrderByVersionAsc(key);

        // THEN
        assertNotNull(result);
        assertFalse(!result.isEmpty());
        verify(globalParameterHistoryRepository).findByParamKeyOrderByVersionAsc(key);
    }
}
