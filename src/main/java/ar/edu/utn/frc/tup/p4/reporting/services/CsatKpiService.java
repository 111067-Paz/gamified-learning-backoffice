package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.kpi.CsatKpiDto;

import java.util.List;

/**
 * Use case of the CSAT KPIs (HU13): the KPIs of one course for its PROFESSOR
 * or an ADMIN, and the platform view reserved to the ADMIN. Both apply the
 * PAR-18 minimum sample and wait for the survey to close, whatever the role.
 */
public interface CsatKpiService {

    /**
     * Returns the CSAT KPIs of one course. Throws {@code AccessDeniedException}
     * (403) when the caller may not read the course.
     *
     * @param courseId course identifier, not blank
     * @return the KPIs, or why they are hidden, with the freshness of the data
     * @throws IllegalArgumentException when the course id is null or blank
     */
    CsatKpiDto getCourseKpis(String courseId);

    // The consolidated goes first with the platform marker as its course id,
    // which no real course can carry (V22). The courses follow sorted by id,
    // never by a metric: there is no ranking.
    /**
     * Returns the platform view: the consolidated KPIs and one entry per course.
     * Throws {@code AccessDeniedException} (403) when the caller is not an ADMIN.
     *
     * @return the consolidated first, then every course sorted by id
     */
    List<CsatKpiDto> getPlatformKpis();
}
