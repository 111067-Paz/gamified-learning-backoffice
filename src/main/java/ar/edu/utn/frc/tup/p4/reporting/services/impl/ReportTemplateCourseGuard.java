package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// The scope resolver applies the scope to the current transaction and needs
// one to be active. It runs here, in its own read-only transaction, so the
// write of the template stays outside it.
/**
 * Checks that the caller may use the course of a template (US-15): an ADMIN
 * any course or the platform, a PROFESSOR only a course they teach.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportTemplateCourseGuard {

    /** Decides and applies the scope of the caller. */
    private final ReportScopeResolver reportScopeResolver;

    /**
     * Checks the course of a template for the caller of the request.
     * Throws {@code AccessDeniedException} (403) when the caller may not use it.
     *
     * @param courseId the course, or null for the platform
     */
    public void authorize(String courseId) {
        reportScopeResolver.resolve(courseId);
    }
}
