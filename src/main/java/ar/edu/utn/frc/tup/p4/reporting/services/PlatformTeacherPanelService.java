package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.panel.TeacherPanelResponseDto;

/**
 * Teacher panel of the whole platform (HU12): every course together, for the administrator.
 */
public interface PlatformTeacherPanelService {

    /**
     * Retrieves the teacher panel of every course of the platform. Each student row keeps its
     * course, and a student enrolled in two courses has a row in each. The panel has no course
     * and no lives configuration, which belong to one cohort.
     *
     * @return teacher panel of the platform
     */
    TeacherPanelResponseDto getPlatformPanel();
}
