\set ON_ERROR_STOP on
BEGIN READ ONLY;
SET LOCAL statement_timeout = '30s';
SET LOCAL row_security = off;

-- A candidate is NOT proof that the identifier can safely be invalidated.
WITH evidence AS (
    SELECT e.event_id, e.organization_id, e.event_type,
           e.payload ->> 'enrollment_id' AS bad_course_id,
           e.payload ->> 'course_cohort_id' AS correct_cohort_id,
           COALESCE((NOT e.payload ? 'courseCohortId'
                     OR (jsonb_typeof(e.payload -> 'courseCohortId') = 'string'
                         AND e.payload ->> 'courseCohortId' = e.payload ->> 'course_cohort_id'))
                    AND (NOT e.payload ? 'enrollmentId'
                         OR (jsonb_typeof(e.payload -> 'enrollmentId') = 'string'
                             AND e.payload ->> 'enrollmentId' = e.payload ->> 'enrollment_id')), false)
               AS aliases_agree
    FROM reporting.ingested_event e
    WHERE e.organization_id = :'organization_id'::uuid
      AND e.topic = 'courses.events' AND e.source_team = 'T02'
      AND e.producer IN ('tema-02-cursos', 'tema-02-cursos-matricula')
      AND e.event_type IN ('STUDENT_ENROLLED', 'STUDENT_UNENROLLED')
      AND jsonb_typeof(e.payload -> 'enrollment_id') = 'string'
      AND jsonb_typeof(e.payload -> 'course_cohort_id') = 'string'
), pairs AS (
    SELECT bad_course_id, organization_id,
           array_agg(DISTINCT correct_cohort_id) AS possible_cohorts,
           array_agg(DISTINCT event_id) AS source_events,
           bool_and(aliases_agree) AS aliases_agree
    FROM evidence
    WHERE bad_course_id <> correct_cohort_id
    GROUP BY bad_course_id, organization_id
)
SELECT c.course_id, c.organization_id, c.registered_at, c.invalidated_at,
       p.possible_cohorts, p.source_events,
       cardinality(p.possible_cohorts) <> 1 AS ambiguous,
       NOT p.aliases_agree AS conflicting_alias,
       'CANDIDATE_ONLY: Courses existence and reference review required' AS review_status
FROM reporting.course_organization c
JOIN pairs p ON p.bad_course_id = c.course_id AND p.organization_id = c.organization_id
ORDER BY c.course_id;

ROLLBACK;
