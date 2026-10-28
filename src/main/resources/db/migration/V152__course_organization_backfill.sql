-- V152: register the historical courses of the first organization (TUP).
-- V150 created reporting.course_organization empty, and the guards that resolve a course to its
-- organization answer 404 (or send the event to the DLT) for any course missing from it. Every row
-- that existed before V150 belongs to TUP, so the courses those rows mention are registered here
-- without waiting for a new course event. Idempotent: existing associations are never changed.

-- The tables below force row level security; the migration runs as the system scope.
SELECT set_config('app.current_organization', 'SYSTEM', true);

INSERT INTO reporting.course_organization (course_id, organization_id)
SELECT DISTINCT known.course_id, '00000000-0000-4000-8000-000000000001'::uuid
FROM (
    SELECT course_id FROM reporting.cohort_roster
        WHERE organization_id = '00000000-0000-4000-8000-000000000001'
    UNION
    SELECT course_id FROM reporting.student_activity_summary
        WHERE organization_id = '00000000-0000-4000-8000-000000000001'
    UNION
    SELECT course_id FROM reporting.student_challenge_outcome
        WHERE organization_id = '00000000-0000-4000-8000-000000000001'
    UNION
    SELECT course_id FROM reporting.survey_summary
        WHERE organization_id = '00000000-0000-4000-8000-000000000001'
    UNION
    SELECT course_id FROM reporting.alert
        WHERE organization_id = '00000000-0000-4000-8000-000000000001'
    UNION
    SELECT course_id FROM reporting.alert_threshold
        WHERE organization_id = '00000000-0000-4000-8000-000000000001'
) AS known
WHERE known.course_id IS NOT NULL
  AND btrim(known.course_id) <> ''
  AND NOT EXISTS (
      SELECT 1 FROM reporting.course_organization registered
      WHERE registered.course_id = known.course_id)
ON CONFLICT (course_id) DO NOTHING;
