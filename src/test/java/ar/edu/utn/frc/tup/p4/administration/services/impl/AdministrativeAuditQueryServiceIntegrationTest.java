package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.TestConstructor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the administrative audit service against a real JPA repository (FX-03):
 * the specifications, the newest-first order and the offset/limit window.
 */
@DataJpaTest
@Tag("unit")
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class AdministrativeAuditQueryServiceIntegrationTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 10, 1, 12, 0, 0);

    private final GlobalParameterHistoryRepository repository;

    private AdministrativeAuditQueryServiceImpl service;

    AdministrativeAuditQueryServiceIntegrationTest(GlobalParameterHistoryRepository repository) {
        this.repository = repository;
    }

    @BeforeEach
    void setUp() {
        service = new AdministrativeAuditQueryServiceImpl(repository, new AuditEntryMapper());
        save("PAR-01", 1, "SYSTEM_SEED", BASE);
        save("PAR-13", 1, "SYSTEM_SEED", BASE.plusMinutes(1));
        save("PAR-13", 2, "usr-admin-1", BASE.plusDays(1));
        save("PAR-13", 3, "usr-admin-2", BASE.plusDays(2));
    }

    private void save(String key, int version, String author, LocalDateTime at) {
        repository.saveAndFlush(GlobalParameterHistory.builder()
                .paramKey(key)
                .value(version)
                .version(version)
                .reason("change " + version)
                .updatedBy(author)
                .updatedAt(at)
                .build());
    }

    private static List<String> resourcesAndVersions(AuditPageDto page) {
        return page.getItems().stream()
                .map(AuditEntryDto::getPayload)
                .map(payload -> payload.get("resource") + "#" + payload.get("version"))
                .toList();
    }

    @Test
    @DisplayName("Without filters every change is returned, newest first")
    void findAuditEvents_withoutFilters_returnsAllNewestFirst() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#3", "PAR-13#2", "PAR-13#1", "PAR-01#1");
        assertThat(page.getTotal()).isEqualTo(4L);
        assertThat(page.getNextOffset()).isNull();
    }

    @Test
    @DisplayName("Resource and actor filters combine with AND")
    void findAuditEvents_resourceAndActor_returnsOnlyMatchingRows() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().resource(" PAR-13 ").actorId("usr-admin-1").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#2");
        assertThat(page.getTotal()).isEqualTo(1L);
    }

    @Test
    @DisplayName("The time range includes both ends")
    void findAuditEvents_timeRange_includesBothEnds() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder()
                .from(Instant.parse("2026-10-01T12:01:00Z"))
                .to(Instant.parse("2026-10-02T12:00:00Z"))
                .build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#2", "PAR-13#1");
    }

    @Test
    @DisplayName("Offset and limit read a window that does not start at a page boundary")
    void findAuditEvents_offsetAndLimit_readsTheWindow() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().offset(1).limit(2).build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#2", "PAR-13#1");
        assertThat(page.getTotal()).isEqualTo(4L);
        assertThat(page.getNextOffset()).isEqualTo(3);
    }
}
