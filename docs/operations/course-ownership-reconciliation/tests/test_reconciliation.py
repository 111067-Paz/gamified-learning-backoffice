"""Exercise the actual operator scripts in a disposable PostgreSQL container, without a build."""

import pathlib
from concurrent.futures import ThreadPoolExecutor
import subprocess
import time
import unittest
import uuid


ROOT = pathlib.Path(__file__).resolve().parents[4]
OPERATIONS = ROOT / "docs/operations/course-ownership-reconciliation"
MIGRATION = ROOT / "src/main/resources/db/migration/V181__course_organization_invalidation.sql"
ORG = "00000000-0000-4000-8000-000000000001"
BAD = "02f49488-634e-461b-b986-de4127583823"
COHORT = "ae5f644b-d588-4ccc-bf8a-306a198f3632"
EVENT = "f4861886-6fb8-4bf9-9f7d-8ca0bce76358"
BATCH = "00000000-0000-4000-8000-000000000099"


class ReconciliationTest(unittest.TestCase):
    """All database mutations are confined to the newly created fixture container."""

    @classmethod
    def setUpClass(cls):
        cls.container = "ownership-repair-test-" + uuid.uuid4().hex[:12]
        subprocess.run([
            "docker", "run", "--detach", "--name", cls.container,
            "--env", "POSTGRES_PASSWORD=fixture-only", "--env", "POSTGRES_DB=ownership_fixture",
            "postgres:16",
        ], check=True, capture_output=True, text=True)
        cls.addClassCleanup(cls.remove_container)
        for _ in range(60):
            result = subprocess.run([
                "docker", "exec", cls.container, "psql", "-h", "127.0.0.1", "-U", "postgres",
                "-d", "ownership_fixture", "-Atc", "SELECT 1",
            ], capture_output=True, text=True)
            if result.returncode == 0:
                break
            time.sleep(0.5)
        else:
            raise RuntimeError("Disposable PostgreSQL did not become ready")
        subprocess.run(["docker", "cp", str(OPERATIONS), cls.container + ":/operations"], check=True)
        subprocess.run(["docker", "cp", str(MIGRATION), cls.container + ":/migration.sql"], check=True)

    @classmethod
    def remove_container(cls):
        subprocess.run(["docker", "rm", "--force", cls.container], check=True, capture_output=True)

    def sql(self, statement, succeeds=True):
        result = subprocess.run([
            "docker", "exec", "--interactive", self.container, "psql", "-X", "-U", "postgres",
            "-d", "ownership_fixture", "-v", "ON_ERROR_STOP=1", "-At",
        ], input=statement, capture_output=True, text=True, encoding="utf-8")
        if succeeds:
            self.assertEqual(0, result.returncode, result.stderr)
        else:
            self.assertNotEqual(0, result.returncode, "Expected script to reject the fixture")
        return result

    def setUp(self):
        self.sql(f"""
DROP SCHEMA IF EXISTS reporting CASCADE;
CREATE SCHEMA reporting;
DO $$ BEGIN
 IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='backoffice_rls') THEN
  CREATE ROLE backoffice_rls NOLOGIN;
 END IF;
END $$;
GRANT USAGE ON SCHEMA reporting TO backoffice_rls;
ALTER DEFAULT PRIVILEGES IN SCHEMA reporting GRANT SELECT ON TABLES TO backoffice_rls;
CREATE TABLE reporting.course_organization (
 course_id VARCHAR(64) PRIMARY KEY, organization_id UUID NOT NULL,
 registered_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE TABLE reporting.ingested_event (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), event_id VARCHAR(100), source_team VARCHAR(50),
 topic VARCHAR(150), event_type VARCHAR(100), producer VARCHAR(100), organization_id UUID,
 occurred_at TIMESTAMPTZ DEFAULT now(), received_at TIMESTAMPTZ DEFAULT now(), payload JSONB);
CREATE TABLE reporting.cohort_roster (course_id VARCHAR(64), organization_id UUID);
INSERT INTO reporting.course_organization VALUES ('{BAD}','{ORG}','2026-11-14T00:29:09.246727Z');
INSERT INTO reporting.ingested_event(event_id,source_team,topic,event_type,producer,organization_id,payload)
 VALUES ('{EVENT}','T02','courses.events','STUDENT_ENROLLED','tema-02-cursos-matricula','{ORG}',
 '{{"enrollment_id":"{BAD}","course_cohort_id":"{COHORT}"}}');
\\i /migration.sql
""")

    def manifest(self, overrides="", bad=BAD, cohort=COHORT, event=EVENT, approved="true"):
        return f"""
\\set batch_id '{BATCH}'
\\i /operations/manifest.sql
INSERT INTO course_ownership_manifest
 (bad_course_id,organization_id,expected_registered_at,correct_cohort_id,source_event_id,
 approved,courses_checked,references_checked,review_reference)
 VALUES ('{bad}','{ORG}','2026-11-14T00:29:09.246727Z','{cohort}','{event}',
 {approved},true,true,'fixture approval and authoritative Courses check');
{overrides}
"""

    def apply(self, overrides="", succeeds=True, **kwargs):
        return self.sql(self.manifest(overrides, **kwargs) + "\\i /operations/apply.sql\n", succeeds)

    def rollback(self, succeeds=True):
        return self.sql(f"\\set batch_id '{BATCH}'\n\\i /operations/rollback.sql\n", succeeds)

    def assert_untouched(self):
        actual = self.sql("SELECT count(*) FROM reporting.course_organization WHERE invalidated_at IS NOT NULL;").stdout
        self.assertEqual("0", actual.strip())
        self.assertEqual("0", self.sql("SELECT count(*) FROM reporting.course_organization_repair;").stdout.strip())

    def test_preview_is_read_only_and_schema_does_not_backfill(self):
        fields = self.preview_fields()
        self.assertEqual(BAD, fields[0])
        self.assertEqual(ORG, fields[1])
        self.assertEqual("2026-11-14 00:29:09.246727+00", fields[2])
        self.assertEqual("", fields[3])
        self.assertEqual("{" + COHORT + "}", fields[4])
        self.assertEqual("{" + EVENT + "}", fields[5])
        self.assertEqual(["f", "f"], fields[6:8])
        self.assertIn("CANDIDATE_ONLY", fields[8])
        self.assert_untouched()

    def preview_fields(self):
        result = self.sql(f"\\set organization_id '{ORG}'\n\\i /operations/preview.sql\n")
        rows = [line.split("|") for line in result.stdout.splitlines() if line.startswith(BAD + "|")]
        self.assertEqual(1, len(rows), result.stdout)
        self.assertEqual(9, len(rows[0]), result.stdout)
        return rows[0]

    def test_preview_exposes_ambiguous_replacement(self):
        alternate = "00000000-0000-4000-8000-000000000077"
        self.sql(f"INSERT INTO reporting.ingested_event(event_id,source_team,topic,event_type,producer,organization_id,payload) VALUES ('second','T02','courses.events','STUDENT_ENROLLED','tema-02-cursos-matricula','{ORG}', '{{\"enrollment_id\":\"{BAD}\",\"course_cohort_id\":\"{alternate}\"}}');")
        fields = self.preview_fields()
        self.assertIn(COHORT, fields[4])
        self.assertIn(alternate, fields[4])
        self.assertIn(EVENT, fields[5])
        self.assertIn("second", fields[5])
        self.assertEqual(["t", "f"], fields[6:8])
        self.assertIn("CANDIDATE_ONLY", fields[8])
        self.assert_untouched()

    def test_preview_exposes_conflicting_cohort_alias(self):
        self.sql("UPDATE reporting.ingested_event SET payload=payload || '{\"courseCohortId\":\"00000000-0000-4000-8000-000000000055\"}'::jsonb;")
        fields = self.preview_fields()
        self.assertEqual("{" + COHORT + "}", fields[4])
        self.assertEqual("{" + EVENT + "}", fields[5])
        self.assertEqual(["f", "t"], fields[6:8])
        self.assertIn("CANDIDATE_ONLY", fields[8])
        self.assert_untouched()

    def test_apply_replay_rollback_and_rollback_replay(self):
        self.apply()
        self.apply()
        self.assertEqual("1", self.sql("SELECT count(*) FROM reporting.course_organization_repair;").stdout.strip())
        self.assertEqual(COHORT, self.sql(
            "SELECT course_id FROM reporting.course_organization WHERE invalidated_at IS NULL;").stdout.strip())
        self.rollback()
        self.rollback()
        self.assertEqual("2", self.sql("SELECT count(*) FROM reporting.course_organization WHERE invalidated_at IS NULL;").stdout.strip())
        self.assertEqual("1", self.sql(
            "SELECT count(*) FROM reporting.course_organization_repair WHERE restored_at IS NOT NULL;").stdout.strip())
        self.apply(succeeds=False)

    def test_unapproved_candidate_aborts(self):
        self.apply(approved="false", succeeds=False)
        self.assert_untouched()

    def test_missing_source_event_aborts(self):
        self.apply(event="00000000-0000-4000-8000-000000000088", succeeds=False)
        self.assert_untouched()

    def test_stale_timestamp_aborts(self):
        self.apply("UPDATE course_ownership_manifest SET expected_registered_at='2020-01-01Z';", succeeds=False)
        self.assert_untouched()

    def test_wrong_organization_aborts(self):
        self.apply("UPDATE course_ownership_manifest SET organization_id='00000000-0000-4000-8000-000000000002';", succeeds=False)
        self.assert_untouched()

    def test_conflicting_correct_owner_aborts(self):
        self.sql(f"INSERT INTO reporting.course_organization(course_id,organization_id) VALUES ('{COHORT}', '00000000-0000-4000-8000-000000000002');")
        self.apply(succeeds=False)
        self.assert_untouched()

    def test_ambiguous_source_evidence_aborts(self):
        self.sql(f"INSERT INTO reporting.ingested_event(event_id,source_team,topic,event_type,producer,organization_id,payload) VALUES ('second','T02','courses.events','STUDENT_ENROLLED','tema-02-cursos-matricula','{ORG}', '{{\"enrollment_id\":\"{BAD}\",\"course_cohort_id\":\"00000000-0000-4000-8000-000000000077\"}}');")
        self.apply(succeeds=False)
        self.assert_untouched()

    def test_legitimate_reference_aborts(self):
        self.sql(f"INSERT INTO reporting.cohort_roster VALUES ('{BAD}','{ORG}');")
        self.apply(succeeds=False)
        self.assert_untouched()

    def test_invalid_batch_is_atomic(self):
        second = f"INSERT INTO course_ownership_manifest SELECT '00000000-0000-4000-8000-000000000066',organization_id,expected_registered_at,correct_cohort_id,source_event_id,approved,courses_checked,references_checked,review_reference FROM course_ownership_manifest;"
        self.apply(second, succeeds=False)
        self.assert_untouched()

    def test_manifest_reuse_and_diverged_rollback_are_rejected(self):
        self.apply()
        self.apply("UPDATE course_ownership_manifest SET review_reference='changed approval';", succeeds=False)
        self.sql(f"UPDATE reporting.course_organization SET invalidation_reason='OTHER_REASON' WHERE course_id='{BAD}';")
        self.rollback(succeeds=False)

    def test_journal_not_readable_by_reporting_role(self):
        actual = self.sql("SELECT has_table_privilege('backoffice_rls','reporting.course_organization_repair','SELECT');").stdout
        self.assertEqual("f", actual.strip())

    def test_concurrent_identical_apply_serializes(self):
        with ThreadPoolExecutor(max_workers=2) as pool:
            outcomes = list(pool.map(lambda _: self.apply(), range(2)))
        self.assertEqual([0, 0], [outcome.returncode for outcome in outcomes])
        self.assertEqual("1", self.sql("SELECT count(*) FROM reporting.course_organization_repair;").stdout.strip())

    def test_overlapping_bad_and_replacement_set_aborts(self):
        self.apply(f"INSERT INTO course_ownership_manifest SELECT '{COHORT}',organization_id,expected_registered_at,'00000000-0000-4000-8000-000000000055',source_event_id,approved,courses_checked,references_checked,review_reference FROM course_ownership_manifest;", succeeds=False)
        self.assert_untouched()

    def test_same_replacement_in_two_organizations_aborts(self):
        self.apply("INSERT INTO course_ownership_manifest SELECT '00000000-0000-4000-8000-000000000066','00000000-0000-4000-8000-000000000002',expected_registered_at,correct_cohort_id,source_event_id,approved,courses_checked,references_checked,review_reference FROM course_ownership_manifest;", succeeds=False)
        self.assert_untouched()

    def test_conflicting_cohort_alias_aborts(self):
        self.sql("UPDATE reporting.ingested_event SET payload=payload || '{\"courseCohortId\":\"00000000-0000-4000-8000-000000000055\"}'::jsonb;")
        self.apply(succeeds=False)
        self.assert_untouched()

    def test_non_bypassrls_operator_is_rejected(self):
        self.sql(f"""
CREATE ROLE limited_repair NOLOGIN;
GRANT USAGE ON SCHEMA reporting TO limited_repair;
GRANT ALL ON ALL TABLES IN SCHEMA reporting TO limited_repair;
INSERT INTO reporting.cohort_roster VALUES ('{BAD}','00000000-0000-4000-8000-000000000002');
ALTER TABLE reporting.cohort_roster ENABLE ROW LEVEL SECURITY;
ALTER TABLE reporting.cohort_roster FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_only ON reporting.cohort_roster
 USING (organization_id::text=current_setting('app.current_organization',true));
""")
        hidden = self.sql(f"SET ROLE limited_repair; SET app.current_organization='{ORG}'; SELECT count(*) FROM reporting.cohort_roster;")
        self.assertEqual("0", hidden.stdout.strip().splitlines()[-1])
        statement = "SET ROLE limited_repair;\n" + self.manifest() + "\\i /operations/apply.sql\n"
        result = self.sql(statement, succeeds=False)
        self.assertIn("BYPASSRLS operator", result.stderr)
        self.assert_untouched()

    def test_authoritative_confirmation_is_required(self):
        self.apply("UPDATE course_ownership_manifest SET courses_checked=false;", succeeds=False)
        self.assert_untouched()

    def test_wrong_event_type_is_not_repair_evidence(self):
        self.sql("UPDATE reporting.ingested_event SET event_type='OTHER_EVENT';")
        self.apply(succeeds=False)
        self.assert_untouched()

    def test_schema_rejects_partial_invalidation_metadata(self):
        self.sql(f"UPDATE reporting.course_organization SET invalidated_at=now() WHERE course_id='{BAD}';", succeeds=False)
        self.assert_untouched()


if __name__ == "__main__":
    unittest.main(verbosity=2)
