-- Load once per psql session, then INSERT or \copy an explicitly reviewed manifest.
CREATE TEMP TABLE course_ownership_manifest (
    bad_course_id TEXT PRIMARY KEY,
    organization_id UUID NOT NULL,
    expected_registered_at TIMESTAMPTZ NOT NULL,
    correct_cohort_id TEXT NOT NULL,
    source_event_id UUID NOT NULL,
    approved BOOLEAN NOT NULL DEFAULT false,
    courses_checked BOOLEAN NOT NULL DEFAULT false,
    references_checked BOOLEAN NOT NULL DEFAULT false,
    review_reference TEXT NOT NULL CHECK (btrim(review_reference) <> '')
);
