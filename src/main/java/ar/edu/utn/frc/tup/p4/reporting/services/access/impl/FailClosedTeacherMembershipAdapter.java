package ar.edu.utn.frc.tup.p4.reporting.services.access.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Teacher membership while the T02 contract (C3) is not signed: nobody is a
 * member, so a professor gets 403 and only ADMIN reads the reports (D-04).
 */
@Slf4j
@Component
@NoArgsConstructor
@ConditionalOnProperty(name = "reporting.access.t02-membership-enabled", havingValue = "false",
        matchIfMissing = true)
public class FailClosedTeacherMembershipAdapter implements TeacherMembershipPort {

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isMember(String courseId, String teacherId) {
        log.debug("Teacher membership of {} in {} denied: T02 integration is disabled", teacherId, courseId);
        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isMember(String courseId, String teacherId, String organizationId) {
        log.debug("Teacher membership of {} in {} denied: T02 integration is disabled", teacherId, courseId);
        return false;
    }
}
