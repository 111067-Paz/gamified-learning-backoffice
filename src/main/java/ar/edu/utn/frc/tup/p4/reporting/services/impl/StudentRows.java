package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Shapes one student summary into the cells of the student exports.
 */
final class StudentRows {

    /** Static helpers only: it must not be instantiated. */
    private StudentRows() {
    }

    /**
     * Cells of the cohort summary and teacher panel exports.
     * @param s student summary
     * @param student readable student label
     * @param course readable course label
     * @param zone zone of the report engine
     * @return the row, one cell per column
     */
    static List<String> activityRow(final StudentActivitySummaryDto s, final String student,
                                    final String course, final ZoneId zone) {
        return List.of(student, course,
                count(s.getAttempts()), count(s.getPassed()), count(s.getFailed()),
                count(s.getChallengesPassed()), count(s.getChallengesFailed()), count(s.getLivesExhausted()),
                riskLabel(s.getRiskLevel()), lastActivity(s.getLastActivityAt(), zone));
    }

    /**
     * Cells of the students at risk export: the risk level comes third.
     * @param s student summary
     * @param student readable student label
     * @param course readable course label
     * @param zone zone of the report engine
     * @return the row, one cell per column
     */
    static List<String> riskRow(final StudentActivitySummaryDto s, final String student,
                                final String course, final ZoneId zone) {
        return List.of(student, course, riskLabel(s.getRiskLevel()),
                count(s.getAttempts()), count(s.getPassed()), count(s.getFailed()),
                count(s.getChallengesPassed()), count(s.getChallengesFailed()), count(s.getLivesExhausted()),
                lastActivity(s.getLastActivityAt(), zone));
    }

    private static String count(final Integer value) {
        return value != null ? String.valueOf(value) : "0";
    }

    /**
     * Readable label of a risk level, shared with the dynamic report export.
     *
     * @param level risk level, possibly null
     * @return the label; empty when the level is null
     */
    static String riskLabel(final RiskLevel level) {
        if (level == null) {
            return "";
        }
        return switch (level) {
            case RED -> "Riesgo alto";
            case YELLOW -> "Riesgo medio";
            case GREEN -> "Riesgo bajo";
        };
    }

    private static String lastActivity(final OffsetDateTime value, final ZoneId zone) {
        return value != null ? ExportCells.formatDateTime(value, zone) : "";
    }
}
