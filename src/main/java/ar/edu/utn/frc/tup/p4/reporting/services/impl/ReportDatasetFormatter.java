package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper component that formats datasets into tabular rows.
 */
@Component
@RequiredArgsConstructor
public class ReportDatasetFormatter {

    /** Query service for cohort and student summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /**
     * Resolves CSV headers for the requested export type.
     *
     * @param type export type
     * @return list of column headers
     */
    public List<String> getHeaders(final ExportType type) {
        // passed and failed count attempts; the risk level and the panel rates
        // count settled challenges, so both pairs go out to match the screen.
        if (type == ExportType.COHORT_SUMMARY || type == ExportType.TEACHER_PANEL) {
            return List.of("studentId", "courseId", "attempts", "passed", "failed",
                    "challengesPassed", "challengesFailed", "livesExhausted", "riskLevel", "lastActivityAt");
        }
        return List.of("metric", "courseId", "value", "generatedAt");
    }

    /**
     * Builds data rows for the export type and scope.
     *
     * @param type export type
     * @param courseId optional course identifier
     * @param timestamp generation timestamp
     * @return tabular data rows
     */
    public List<List<String>> getRows(final ExportType type, final String courseId, final String timestamp) {
        if (type == ExportType.COHORT_SUMMARY || type == ExportType.TEACHER_PANEL) {
            return buildCohortRows(courseId);
        }
        final String targetCourse = courseId != null ? courseId : "ALL";
        return List.of(List.of("DYNAMIC_METRICS_SUMMARY", targetCourse, "SUCCESS", timestamp));
    }

    private List<List<String>> buildCohortRows(final String courseId) {
        final List<List<String>> rows = new ArrayList<>();
        if (courseId == null) {
            return rows;
        }
        final List<StudentActivitySummaryDto> summaries = cohortSummaryQuery.getCohortSummary(courseId);
        if (summaries == null) {
            return rows;
        }
        for (StudentActivitySummaryDto s : summaries) {
            rows.add(buildStudentRow(s));
        }
        return rows;
    }

    private List<String> buildStudentRow(final StudentActivitySummaryDto s) {
        return List.of(
                s.getStudentId() != null ? s.getStudentId() : "",
                s.getCourseId() != null ? s.getCourseId() : "",
                s.getAttempts() != null ? String.valueOf(s.getAttempts()) : "0",
                s.getPassed() != null ? String.valueOf(s.getPassed()) : "0",
                s.getFailed() != null ? String.valueOf(s.getFailed()) : "0",
                s.getChallengesPassed() != null ? String.valueOf(s.getChallengesPassed()) : "0",
                s.getChallengesFailed() != null ? String.valueOf(s.getChallengesFailed()) : "0",
                s.getLivesExhausted() != null ? String.valueOf(s.getLivesExhausted()) : "0",
                s.getRiskLevel() != null ? s.getRiskLevel().name() : "",
                s.getLastActivityAt() != null ? s.getLastActivityAt().toString() : ""
        );
    }
}
