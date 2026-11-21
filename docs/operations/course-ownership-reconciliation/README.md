# Repair enrollment identifiers registered as course ownership

This is **operator-only tooling, not an automatic production repair**. Deploy the consumer prevention and V181 schema first. Do not run apply merely because preview returns a candidate. The report layout, frontend and authorization are unchanged.

## Scope and relation to Platform exports

Platform `ORGANIZATION_SUMMARY` exports no longer read `reporting.course_organization`: they paginate the
authoritative organization catalog directly from Courses (`GET /api/course/course-cohorts/by-organization`) and
fail closed with `503` on catalog, routing or dependency errors. Contaminated rows in
`reporting.course_organization` therefore do not block Platform `ORGANIZATION_SUMMARY` exports.

This runbook remains the operator procedure to maintain `reporting.course_organization` hygiene for other
reporting readers and ingestion ownership checks that still rely on that table:

1. Use the read-only preview below to identify potential enrollment-key contamination for an organization.
2. Confirm each candidate with Courses and verify ownership and references before requesting repair approval.
3. If the preview does not explain an ownership discrepancy, reconcile the registered ownership list with the
   authoritative cohort list for the same organization. An invalid identifier, a legitimate inactive cohort or an
   invisible resource is not automatically an enrollment-key repair candidate. Coordinate those cases with Courses.

To list malformed active identifiers for one organization, use a read-only session with the approved maintenance
connection. Replace the example UUID with the affected organization. Keep the results in the restricted review record.

```sql
\set organization_id '00000000-0000-4000-8000-000000000001'
BEGIN READ ONLY;
SELECT course_id, registered_at
FROM reporting.course_organization
WHERE organization_id = :'organization_id'::uuid
  AND invalidated_at IS NULL
  AND (course_id IS NULL OR course_id !~*
       '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$')
ORDER BY registered_at, course_id;
ROLLBACK;
```

This lists malformed associations, not approved repair candidates. Do not feed them into the enrollment-key
repair manifest; inspect their provenance and coordinate a separate correction.

## Safety contract

- Ownership rows remain retained. Quarantine sets `invalidated_at` and its reason; the entity restriction hides them from normal ORM readers. Native SQL does not inherit Hibernate restrictions.
- The journal retains the original owner/registration, source event, approved replacement, review reference, batch and database operator. It is not exposed to `PUBLIC` or `backoffice_rls`, including V20's inherited default SELECT grant.
- Apply and rollback require a separately authorized **superuser/BYPASSRLS maintenance operator** with table privileges. The scripts do not grant that role or bypass application authorization. Cross-tenant checks must not run under filtered RLS visibility.
- The tooling never changes historical event payloads, metrics, snapshots or Kafka keys. It never deletes ownership rows or correct cohort associations.
- Apply takes a shared repair advisory lock, ownership/journal locks and short-lived source/reference table locks. Ordinary ingestion may briefly wait. Use a maintenance window and investigate timeout/deadlock errors; never disable guards to proceed.

## 1. Preview and review

Use a reviewed libpq service definition or protected environment variables for connection details. Do not put passwords in commands or commit connection files. In a **fresh psql session** (`psql -X "service=approved-maintenance"`):

```sql
\set organization_id '00000000-0000-4000-8000-000000000001'
\i docs/operations/course-ownership-reconciliation/preview.sql
```

Preview is read-only and reports candidate IDs, original timestamps, source events, replacement choices and alias conflicts. It does not establish resource existence. For every proposed row:

1. Confirm source is a retained trusted enrollment event in the same organization, with distinct enrollment/cohort identifiers and a unique replacement.
2. Independently query the authorized Courses interface/data with its owner: the bad ID must **not** be a real cohort, and the replacement must exist in the named organization. Record the check timestamp, reviewer and evidence location. Do not infer this only from a 404 that might reflect permissions.
3. Review references and legitimate course-event evidence. The script rejects any existing reporting table `course_id` reference to the bad ID; such cases need separate investigation, not a mass identifier replacement.
4. Obtain explicit operator/change approval for this exact candidate set. Export and protect the preview, approved manifest and query evidence according to team policy. No student IDs or full payloads are needed.

Missing source evidence, alias conflicts, ambiguous replacement, historical legitimate use, a quarantined replacement or conflicting owner are **stop conditions**.

## 2. Create the reviewed manifest

The following is a shape example, not approval to repair the incident or all 289 candidates. `approved`, `courses_checked` and `references_checked` are recorded operator assertions, not automatic upstream validation. All default to false.

```sql
\i docs/operations/course-ownership-reconciliation/manifest.sql
-- Load ONLY the reviewed rows in this same psql session.
\copy course_ownership_manifest FROM '/secure/reviewed-manifest.csv' WITH (FORMAT csv, HEADER true)
TABLE course_ownership_manifest;
```

CSV columns, in order:

```text
bad_course_id,organization_id,expected_registered_at,correct_cohort_id,source_event_id,approved,courses_checked,references_checked,review_reference
```

Keep the exact `registered_at` timestamp, including fractional seconds/timezone. Use canonical lowercase UUID identifiers. The nonblank review reference must identify the approved ticket/manifest and authoritative Courses check; do not include credentials or personal data. Do not generate approval flags automatically from preview output.

## 3. Apply the approved batch

Generate one UUID for the batch and retain it with the manifest. Run after rechecking the authoritative Courses evidence is still current:

```sql
\set batch_id '00000000-0000-4000-8000-000000000099'
\i docs/operations/course-ownership-reconciliation/apply.sql
```

Each script owns its transaction; do not wrap it inside another transaction. `ON_ERROR_STOP` and exceptions abort on any failed guard. After an error, discard the failed session or explicitly `ROLLBACK` before inspection. The whole batch is validated before changes. Apply ensures the correct owner, records journal evidence and invalidates only reviewed rows atomically. An identical batch/manifest reapply is a no-op only while the exact accepted state and evidence remain valid. Changed or already rolled-back batches cannot be reused; use a newly reviewed batch for any future repair.

### Verify before declaring recovery

- Confirm the journal and retained original rows agree with the approved manifest.
- Confirm normal repository reads no longer return quarantined IDs and still return the correct cohorts. SQL-only tests are **not** proof of Hibernate behavior.
- Confirm other reporting readers that consult `reporting.course_organization` reflect the repaired ownership rows; optionally run a smoke check of the Platform `ORGANIZATION_SUMMARY` export (which reads directly from `GET /api/course/course-cohorts/by-organization`) and verify Settings has not regressed.
- Confirm new enrollment events register cohort IDs rather than enrollment IDs.

Repairing a reviewed batch does not validate any remaining unreviewed associations in `reporting.course_organization`.
For Platform `ORGANIZATION_SUMMARY` exports, unrecognized catalog responses and dependency failures fail closed with `503`.

## 4. Guarded rollback and limitations

After separate approval, a fresh privileged psql session can restore only the selected batch:

```sql
\set batch_id '00000000-0000-4000-8000-000000000099'
\i docs/operations/course-ownership-reconciliation/rollback.sql
```

Rollback checks original owner/time and exact journal-matched invalidation before clearing it, records restoration and is safe to repeat only while state remains unchanged. It retains correct cohort mappings and all journal history. Diverged state aborts rather than overwriting later work.

**Rolling back the data repair makes the known bad IDs visible again in `reporting.course_organization` for all
reporting readers that query that table** (while Platform `ORGANIZATION_SUMMARY` exports read directly from
T02's `GET /api/course/course-cohorts/by-organization` catalog and fail closed with `503` on catalog or dependency
errors). Reverting the application to a version without the `@SQLRestriction` also exposes quarantined rows, and
reverting the consumer re-enables contamination. Coordinate application/data rollback and reassess the incident.
Never drop V181 columns or the repair journal.

## Events of a quarantined identifier

An invalidated row keeps its primary key, so `insertIfAbsent` inserts nothing, and the application no longer sees it (`@SQLRestriction("invalidated_at IS NULL")`). A later Courses event keyed by that identifier is therefore dead-lettered with reason `ORGANIZATION_MISMATCH`: this is the quarantine working, not a tenant conflict. Before replaying such a dead letter, check the repair journal (`reporting.course_organization_repair`) for the identifier.

## Local verification

```powershell
./mvnw test -Dtest=CourseOwnershipReconciliationScriptsIntegrationTest
```

`CourseOwnershipReconciliationScriptsIntegrationTest` starts a disposable `postgres:16-alpine` with Testcontainers, copies the **actual** migration and operator scripts into it and runs them with `psql`, as an operator would. Fixtures are synthetic and nothing connects to a service or production database. The repository side of the invalidation is covered by `CourseOrganizationInvalidationTest`.
