package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.gitintegration.GitIntegrationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.administration.services.SystemSettingService;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReportMeta;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.OrganizationSummaryFiltersDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.organization.OrganizationReportProfile;
import ar.edu.utn.frc.tup.p4.reporting.repositories.CohortRosterRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.OrganizationNamePort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for OrganizationSummaryReportAssembler")
class OrganizationSummaryReportAssemblerTest {

    private static final UUID ORG_ID = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime GENERATED_AT = OffsetDateTime.of(2026, 11, 13, 12, 0, 0, 0, ZoneOffset.UTC);

    @Mock
    private OrganizationNamePort organizationNamePort;

    @Mock
    private GlobalParameterService globalParameterService;

    @Mock
    private SystemSettingService systemSettingService;

    @Mock
    private GitIntegrationService gitIntegrationService;

    @Mock
    private CohortRosterRepository cohortRosterRepository;

    private OrganizationSummaryReportAssembler assembler() {
        return new OrganizationSummaryReportAssembler(
                organizationNamePort,
                globalParameterService,
                systemSettingService,
                gitIntegrationService,
                cohortRosterRepository);
    }

    @Test
    @DisplayName("Enriches Day-0/Day-1 subtitle, two 4-card KPI rows, 10-column widths and roster zero counts")
    void enrich_fullContext_buildsSubtitleAndEightKpis() {
        // GIVEN
        when(organizationNamePort.findProfile(ORG_ID))
                .thenReturn(Optional.of(new OrganizationReportProfile("UTN FRC", "utn-frc", "ACTIVE")));
        when(globalParameterService.findByKeyForOrganization(
                GlobalParameterService.INSTITUTIONAL_DOMAINS_PARAMETER, ORG_ID))
                .thenReturn(ParameterResponseDto.builder()
                        .key("PAR-26").value(List.of("frc.utn.edu.ar", "alu.frc.utn.edu.ar")).build());
        when(systemSettingService.findSettingValueForOrganization(
                SystemSettingService.TIME_ZONE_SETTING, ORG_ID))
                .thenReturn(Optional.of("America/Argentina/Cordoba"));
        when(gitIntegrationService.find(ORG_ID))
                .thenReturn(GitIntegrationResponseDto.builder()
                        .organizationId(ORG_ID)
                        .provider("GITHUB")
                        .organization("utn-frc-tup")
                        .enabled(true)
                        .status("ACTIVE")
                        .build());
        when(cohortRosterRepository.countStudentsByOrganizationAndCourseIds(ORG_ID, List.of("c1", "c2")))
                .thenReturn(List.<Object[]>of(new Object[] {"c1", 25L}));

        OrganizationSummaryReportAssembler subject = assembler();
        OrganizationSummaryReportAssembler.ExternalContext context = subject.loadExternalContext(ORG_ID);
        List<CourseSummaryItemDto> selected = List.of(
                CourseSummaryItemDto.builder()
                        .id("c1").name("P4-A").subjectName("Programación IV").status("ACTIVE")
                        .startDate(LocalDate.of(2026, 8, 1)).endDate(LocalDate.of(2026, 12, 5))
                        .modality("HYBRID").visibility("PUBLIC")
                        .enrollmentStartDate(LocalDate.of(2026, 10, 1))
                        .enrollmentDeadline(LocalDate.of(2026, 11, 30))
                        .maxStudents(40).aiEnabled(true).calibrationStatus("APPROVED").build(),
                CourseSummaryItemDto.builder()
                        .id("c2").name("SO-B").subjectName("Sistemas Operativos").status("DRAFT")
                        .startDate(LocalDate.of(2026, 11, 20)).endDate(LocalDate.of(2027, 4, 10))
                        .modality("VIRTUAL").visibility("INVITE_ONLY")
                        .enrollmentStartDate(LocalDate.of(2026, 11, 20))
                        .enrollmentDeadline(LocalDate.of(2026, 12, 1))
                        .maxStudents(60).aiEnabled(true).calibrationStatus("PENDING").build());

        // WHEN
        var enrolledMap = subject.countEnrolledByCourse(ORG_ID, selected);
        List<CourseSummaryItemDto> merged = subject.mergeEnrollment(selected, enrolledMap, true);
        ExportReportMeta base = new ExportReportMeta(
                "Informe", "Desc", new ExportReportMeta.Organization("UTN FRC", null), "13/11/2026 09:00", List.of())
                .withLanguage("es");
        ExportReportMeta enriched = subject.enrichMeta(
                base,
                OrganizationSummaryFiltersDto.builder()
                        .from(LocalDate.of(2026, 10, 14))
                        .to(LocalDate.of(2026, 11, 13))
                        .courses(merged).build(),
                context,
                GENERATED_AT);

        // THEN
        assertEquals(25, merged.get(0).getEnrolledStudents());
        assertEquals(0, merged.get(1).getEnrolledStudents());
        assertEquals(4, enriched.info().size());
        assertEquals(4, enriched.secondaryInfo().size());
        assertEquals(10, enriched.columnWidths().size());
        assertEquals(23, enriched.wrapTokensAt());
        assertTrue(enriched.semanticAccents());
        assertTrue(enriched.subtitle().contains("utn-frc (ACTIVE)"));
        assertTrue(enriched.subtitle().contains("frc.utn.edu.ar"));
        assertTrue(enriched.subtitle().contains("America/Argentina/Cordoba"));
        assertEquals("Matrícula vs. cupo", enriched.secondaryInfo().get(0).label());
        assertEquals("25 / 100 (25%)", enriched.secondaryInfo().get(0).value());
        assertEquals("GITHUB: utn-frc-tup (Activa)", enriched.secondaryInfo().get(3).value());
    }

    @Test
    @DisplayName("Degrades gracefully in English when PAR-26, SYS-02, Git and roster throw")
    void enrich_sourcesFail_degradesGracefullyInEnglish() {
        // GIVEN
        when(organizationNamePort.findProfile(ORG_ID)).thenThrow(new IllegalStateException("T01 down"));
        when(globalParameterService.findByKeyForOrganization(
                GlobalParameterService.INSTITUTIONAL_DOMAINS_PARAMETER, ORG_ID))
                .thenThrow(new IllegalStateException("PAR-26 missing"));
        when(systemSettingService.findSettingValueForOrganization(
                SystemSettingService.TIME_ZONE_SETTING, ORG_ID))
                .thenThrow(new IllegalStateException("SYS-02 missing"));
        when(gitIntegrationService.find(ORG_ID)).thenThrow(new IllegalStateException("Git down"));

        OrganizationSummaryReportAssembler subject = assembler();
        OrganizationSummaryReportAssembler.ExternalContext context = subject.loadExternalContext(ORG_ID);
        ExportReportMeta base = new ExportReportMeta(
                "Organization report", "Desc", ExportReportMeta.Organization.NONE, "2026-11-13", List.of())
                .withLanguage("en");

        // WHEN
        ExportReportMeta enriched = subject.enrichMeta(
                base,
                OrganizationSummaryFiltersDto.builder()
                        .from(LocalDate.of(2026, 10, 14))
                        .to(LocalDate.of(2026, 11, 13))
                        .courses(List.of()).build(),
                context,
                GENERATED_AT);

        // THEN
        assertEquals(4, enriched.info().size());
        assertEquals(4, enriched.secondaryInfo().size());
        assertTrue(enriched.subtitle().contains("America/Argentina/Buenos_Aires"));
        assertEquals("Enrollment vs. capacity", enriched.secondaryInfo().get(0).label());
        assertEquals("Not configured", enriched.secondaryInfo().get(3).value());
    }

    @Test
    @DisplayName("Parses comma-separated domains, invalid zones, null roster inputs and closed windows")
    void enrich_edgeVariants_parsesStringsFallbacksAndNulls() {
        // GIVEN
        when(organizationNamePort.findProfile(ORG_ID))
                .thenReturn(Optional.of(new OrganizationReportProfile("UTN", "utn", "")));
        when(globalParameterService.findByKeyForOrganization(
                GlobalParameterService.INSTITUTIONAL_DOMAINS_PARAMETER, ORG_ID))
                .thenReturn(ParameterResponseDto.builder()
                        .key("PAR-26").value(" frc.utn.edu.ar , , cordoba.utn.edu.ar ").build());
        when(systemSettingService.findSettingValueForOrganization(
                SystemSettingService.TIME_ZONE_SETTING, ORG_ID))
                .thenReturn(Optional.of("Not/A_Zone"));
        when(gitIntegrationService.find(ORG_ID))
                .thenReturn(GitIntegrationResponseDto.builder()
                        .organizationId(ORG_ID).provider("GITLAB").enabled(false).status("INACTIVE").build());

        OrganizationSummaryReportAssembler subject = assembler();
        OrganizationSummaryReportAssembler.ExternalContext emptyCtx = subject.loadExternalContext(null);
        OrganizationSummaryReportAssembler.ExternalContext context = subject.loadExternalContext(ORG_ID);
        CourseSummaryItemDto closedInPerson = CourseSummaryItemDto.builder()
                .id("c3").name("Algo").status("ARCHIVED")
                .modality("IN_PERSON").visibility("PRIVATE")
                .enrollmentStartDate(LocalDate.of(2026, 9, 1))
                .enrollmentDeadline(LocalDate.of(2026, 10, 1))
                .maxStudents(50).aiEnabled(false).build();
        CourseSummaryItemDto rosterDisabled = CourseSummaryItemDto.builder()
                .id("c4").name("Bases").status("ACTIVE")
                .maxStudents(null).enrolledStudents(12).aiEnabled(true).calibrationStatus("APPROVED").build();

        // WHEN
        List<CourseSummaryItemDto> mergedDegraded = subject.mergeEnrollment(
                List.of(closedInPerson, rosterDisabled), null, false);
        ExportReportMeta enriched = subject.enrichMeta(
                new ExportReportMeta("Report", "Desc", null, "", List.of()).withLanguage("es"),
                OrganizationSummaryFiltersDto.builder().courses(mergedDegraded).build(),
                context,
                null);
        ExportReportMeta capacityOnly = subject.enrichMeta(
                new ExportReportMeta("Report", "Desc", null, "", List.of()).withLanguage("es"),
                OrganizationSummaryFiltersDto.builder().courses(List.of(closedInPerson)).build(),
                context,
                null);

        // THEN
        assertEquals(List.of(), emptyCtx.domains());
        assertEquals(Map.of(), subject.countEnrolledByCourse(null, mergedDegraded));
        assertEquals(List.of(), subject.mergeEnrollment(List.of(), null, true));
        assertNull(mergedDegraded.get(0).getEnrolledStudents());
        assertEquals(12, mergedDegraded.get(1).getEnrolledStudents());
        assertEquals(OrganizationSummaryRows.ZONE, subject.resolveZone(context));
        assertTrue(enriched.subtitle().contains("utn"));
        assertTrue(enriched.subtitle().contains("frc.utn.edu.ar, cordoba.utn.edu.ar"));
        assertEquals("12 / 50 (24%)", enriched.secondaryInfo().get(0).value());
        assertEquals("— / 50", capacityOnly.secondaryInfo().get(0).value());
        assertEquals("1 cerradas", enriched.secondaryInfo().get(1).value());
        assertEquals("GITLAB (Inactiva)", enriched.secondaryInfo().get(3).value());
    }
}
