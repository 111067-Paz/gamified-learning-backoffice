package ar.edu.utn.frc.tup.p4.reporting.services.access.impl;

import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.reporting.configs.t02.T02ClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.dtos.access.T02CohortMembershipDto;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

/**
 * Teacher membership read from course-service (T02) through the Gateway
 * with GET /course-cohorts/{id}/membership?user_id=. It is true only when
 * T02 says the user may read the cohort with a teaching role; any other
 * outcome is false, so the professor gets 403 and never a 500.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "reporting.access.t02-membership-enabled", havingValue = "true")
public class T02TeacherMembershipAdapter implements TeacherMembershipPort {

    /** Membership lookup of one user in one cohort, relative to the T02 base path. */
    private static final String MEMBERSHIP_PATH = "/course-cohorts/{courseCohortId}/membership?user_id={userId}";

    /** Client to T02, injected by its bean name. */
    private final RestClient t02RestClient;

    /** Settings of the T02 client: which cohort roles count as teaching staff. */
    private final T02ClientProperties properties;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isMember(String courseId, String teacherId) {
        if (!isCanonicalUuid(courseId) || !isCanonicalUuid(teacherId)) {
            log.warn("Teacher membership denied without calling T02: the course or the teacher is not a UUID");
            return false;
        }
        try {
            T02CohortMembershipDto membership = t02RestClient.get()
                    .uri(MEMBERSHIP_PATH, courseId, teacherId)
                    .retrieve()
                    .body(T02CohortMembershipDto.class);
            boolean teaching = isTeachingStaff(membership);
            log.debug("T02 answered the membership of {} in {}: teaching staff = {}", teacherId, courseId, teaching);
            return teaching;
        } catch (HttpClientErrorException rejected) {
            log.info("T02 rejected the membership check of {} in {} with {}", teacherId, courseId,
                    rejected.getStatusCode().value());
            return false;
        } catch (RestClientException unavailable) {
            log.warn("T02 is unavailable, failing closed for {} in {}", teacherId, courseId, unavailable);
            return false;
        } catch (ServiceTokenException noToken) {
            log.error("No service token for T02, failing closed for {} in {}", teacherId, courseId, noToken);
            return false;
        }
    }

    /**
     * Tells whether T02 reports the user as teaching staff of the cohort.
     *
     * @param membership the answer of T02, null when it came without a body
     * @return true when the user may read the cohort with one of the teacher roles
     */
    private boolean isTeachingStaff(T02CohortMembershipDto membership) {
        return membership != null
                && Boolean.TRUE.equals(membership.getCanRead())
                && membership.getRole() != null
                && properties.getTeacherRoles().contains(membership.getRole());
    }

    /**
     * Tells whether the text is a UUID in its canonical form, so nothing else
     * reaches the URL of T02. UUID.fromString alone accepts shortened forms.
     *
     * @param value course or user identifier
     * @return true for the canonical 36 character form, in any letter case
     */
    private static boolean isCanonicalUuid(String value) {
        if (value == null) {
            return false;
        }
        try {
            return UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException notAUuid) {
            return false;
        }
    }
}
