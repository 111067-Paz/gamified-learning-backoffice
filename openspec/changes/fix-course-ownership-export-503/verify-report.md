# Verification: Course ownership export 503

**Change:** `fix-course-ownership-export-503` · **Issue:** #421 · **Date:** 2026-11-17
**Mode:** Strict TDD · **Verdict:** **BLOCKED for merge/archive; draft PR only**
**Summary:** 2 CRITICAL verification gates, 1 WARNING and 1 SUGGESTION. No unresolved implementation defect was found in the final source/SQL review. This is not a claim that Java behavior or production recovery has been verified.

## Completeness

| Metric at verification snapshot | Value |
|---|---|
| Tasks total | 31 |
| Tasks checked before this report | 24 |
| Tasks unchecked before this report | 7 |
| Verification artifact now produced | 5.6; orchestrator may mark its checkbox after accepting this report |
| Runtime gates still incomplete | 5.4 Java baseline/RED/GREEN/repository/export tests; 5.5 actual report comparison |
| Delivery tasks still pending at snapshot | 6.1-6.4 commits, PR, draft status and handoff |

Checked implementation tasks represent source/tooling completion, not executed Java validation. Planning, design, specs and apply-progress were read from OpenSpec. Required Engram artifact searches returned no matching memories; OpenSpec is the approved authoritative backend.

## Execution evidence

| Check | Command/evidence | Result |
|---|---|---|
| Full SQL suite, independent verifier | `python -B docs/operations/course-ownership-reconciliation/tests/test_reconciliation.py` | 20/20 passed, 66.013 seconds, exit 0 |
| Final full SQL suite, implementer | Same command after test-only preview additions | 22/22 passed, 75.918 seconds, exit 0; recorded implementer execution |
| Final preview assertions, independent verifier | Same runner selecting `ReconciliationTest.test_preview_is_read_only_and_schema_does_not_backfill`, `test_preview_exposes_ambiguous_replacement` and `test_preview_exposes_conflicting_cohort_alias` | 3/3 passed, 32.554 seconds, exit 0 |
| Whitespace/static diff | `git diff --check` | Passed, exit 0 |
| Fixture cleanup | `docker ps -a --filter name=ownership-repair-test --format '{{.Names}}'` | No remaining fixture containers at final inspection |
| Java compilation/build | Not run: prohibited by project instructions | BLOCKED, not a failed build result |
| Java unit/integration suite | Not run: current source cannot be validated by stale bytecode | BLOCKED; zero executed Java tests claimed |
| Coverage / Checkstyle / PMD | No source-valid run performed | Unverified; no percentage or lint-pass claim |
| Actual PDF generation/download | No authorized application runtime/repair run performed | UNVERIFIED |

The SQL runner executes the actual V181 migration and operator scripts inside uniquely named disposable PostgreSQL 16 containers. It publishes no ports, builds no images and never connects to production. The final changes after the independent full run only strengthened preview tests; their new assertions were independently executed. SQL success does not prove Hibernate filtering.

## Strict TDD compliance

| Check | Result | Evidence |
|---|---|---|
| TDD Cycle Evidence reported | Present | `apply-progress.md` distinguishes authored tests, source implementation and blocked Java execution |
| Tests authored before implementation | Recorded by implementers; source reviewed | Resolver and invalidation APIs were absent when tests were authored; fixes for alias/whitespace were test-first |
| Executed Java RED / baseline | BLOCKED | No compilation or source-valid Java execution permitted |
| Executed Java GREEN / refactor safety | BLOCKED | No stale `target` classes used as proof |
| SQL RED | Limited | Initial missing-migration setup failure is documented, not misrepresented as a behavioral baseline |
| SQL GREEN and triangulation | Passed | Actual apply/replay/rollback, atomic rejection, conflicts, concurrency, RLS visibility, privileges and preview output assertions |

Strict TDD is **not complete**. The restriction is explicit; there is no silent fallback to Standard Mode.

### Test layers and assertion audit

| Layer | Authored test methods in affected files | Files | Execution |
|---|---:|---:|---|
| Java unit | 77: resolver 14; consumer 63 including 7 newly added methods | 2 | Not run; parameterized invocation counts are not inferred |
| Java repository integration | 4 | 1 | Not run |
| PostgreSQL integration through Python/psql | 22 | 1 | Final suite passed; independent full20 plus final preview3 also passed |
| End-to-end report/PDF | No new executed system test | 0 | Not run |

New assertions verify resolved identifiers, rejection side effects, retained ownership, row visibility, exact preview fields and actual script outcomes. No tautologies or unguarded assertion loops were found. The initial preview test only checked non-mutation; it was strengthened to assert all nine output fields, ambiguity and alias conflict, then re-executed. Repository tests assert both visible valid records and physically retained invalidated records. Java assertion quality is source-reviewed, not execution-proven.

### Changed file coverage

| Production file | Line/branch coverage | Status |
|---|---|---|
| `CourseEventConsumer.java` | Not measured | Java gate open |
| `CourseEventIdentityResolver.java` | Not measured | Java gate open |
| `CourseOrganization.java` | Not measured | ORM gate open |

The configured 90% threshold cannot be evaluated without a permitted source-valid run. Type checking and Java quality-tool results are likewise unverified.

## Spec compliance matrix

Abbreviations: **R** = `CourseEventIdentityResolverTest`; **C** = `CourseEventConsumerTest`; **J** = `CourseOrganizationInvalidationTest`; **S** = `docs/operations/course-ownership-reconciliation/tests/test_reconciliation.py`. **UNVERIFIED** means authored test/source evidence exists but no corresponding Java runtime proof; it is not COMPLIANT.

| Requirement / scenario | Evidence | Result |
|---|---|---|
| Enrollment key differs from cohort | R `resolve_enrollmentEvent_returnsPayloadCohort`; C `onCourseEvent_enrollmentKeyDiffersFromCohort_registersOnlyCohort` | UNVERIFIED Java |
| Key contradicts payload | R `resolve_wrongEnrollmentKey_rejectsIdentity`; C `onCourseEvent_wrongEnrollmentKey_rejectsBeforeOwnership` | UNVERIFIED Java |
| Required identity malformed | R invalid/missing/null payload cases; C malformed cohort rejection | UNVERIFIED Java |
| Enrollment equals cohort | R `resolve_enrollmentEqualsCohort_rejectsIdentity` | UNVERIFIED Java |
| Generic fields cannot override cohort | R generic fields plus priority-alias matching/conflict cases | UNVERIFIED Java |
| Cohort has another owner | C `onCourseEvent_foreignEnrollmentCohort_rejectsOrganization` | UNVERIFIED Java |
| Duplicate enrollment | C `onCourseEvent_duplicateEnrollment_keepsCohortOwnership` | UNVERIFIED Java |
| Lifecycle and legacy surveys retained | Existing C survey/archive/audit cases; R unchanged-key parameterization | UNVERIFIED Java |
| Catalog early skip | Existing C catalog handling; unchanged early return | UNVERIFIED Java |
| Invalidated ownership hidden consistently | J `findById_invalidatedAssociation_returnsEmptyWithoutDeletingRow`, `findAllAndFindAllById_invalidatedAssociation_returnOnlyActiveOwnership`, export discovery | UNVERIFIED ORM |
| Quarantined identifier cannot reactivate | J `insertIfAbsent_invalidatedIdentifier_doesNotReactivateOrReassignIt`; retained PK/native `ON CONFLICT DO NOTHING` | UNVERIFIED ORM |
| Candidate preview | S final three preview cases assert IDs, source events, timestamp, flags and non-mutation | COMPLIANT |
| Approved repair | S `test_apply_replay_rollback_and_rollback_replay`; schema-only fixture | COMPLIANT |
| Missing/changed/conflicting evidence | S source/type/organization/timestamp/owner/ambiguity/reference/alias/approval/attestation/overlap rejection cases | COMPLIANT |
| Repeated/concurrent apply | S exact replay, changed manifest, two concurrent identical calls and journal count | COMPLIANT |
| Guarded rollback | S apply/rollback/replay with journal restoration and correct association retained | COMPLIANT |
| Diverged rollback | S `test_manifest_reuse_and_diverged_rollback_are_rejected` | COMPLIANT |
| Incident report after reconciliation | SQL proves active mapping resolves real cohort; J export-discovery test authored; actual report not generated | PARTIAL; gate C2 |
| Genuine dependency failures retained | Verifier source unchanged; existing `CohortCourseOrganizationVerifierTest` failure cases and summary service tests | UNVERIFIED Java |
| Java execution restriction remains explicit | Config/tasks/apply-progress preserve open gates; no archive/ready claim | COMPLIANT as artifact policy, not runtime |

**Behavioral compliance:** 6 executed SQL scenarios plus the verification-policy artifact scenario = 7/20 established. Twelve Java scenarios remain unverified; the report scenario is partial. This aggregation is represented by the two critical gates below rather than inventing per-test failures.

## Structural correctness and design coherence

- Enrollment-specific resolution occurs before `registerCourse` and idempotency reservation. The partition key remains the enrollment identity; only the payload cohort is registered. Non-enrollment paths and audit transaction boundaries remain unchanged.
- Independent review found two real intermediate defects: a conflicting `courseCohortId` could win projection precedence, and padded canonical fields could differ from projection trimming. Both were corrected with focused regression sources. The final resolver rejects a conflicting/nontext priority alias and edge-padded canonical identifiers. Later generic fields remain ignored when canonical identity exists.
- V181 is schema-only. It retains invalidated ownership rows and a repair journal; `@SQLRestriction` applies the existing entity pattern to ORM reads. Runtime coverage is still required.
- Operator repair requires an explicit reviewed manifest and external Courses attestation. Apply serializes repair/inserts, locks source/reference tables, checks original metadata, source identity, aliases, ambiguity, owner conflicts, replacement overlap and post-insert ownership. All writes are transactional. Ordinary roles cannot rely on filtered RLS visibility; maintenance requires explicit BYPASSRLS/superuser authorization and table privileges.
- Journal access inherited from existing reporting-role default privileges is revoked. Tests demonstrate restricted-role denial. Scripts do not grant maintenance privileges.
- Exact batch replay is guarded; rollback verifies unchanged original state and retains correct cohort mappings and history. It can intentionally reintroduce the known report failure, which the runbook states explicitly.
- No broad 404 suppression, frontend/PDF redesign, scope expansion, endpoint substitution, automatic data backfill, production hard delete or historical snapshot rewrite was introduced.

## Findings and disposition

### CRITICAL verification gates
1. **C1 — Java/runtime TDD validation is unavailable.** Baseline, executed RED/GREEN, changed-source compilation, repository behavior and coverage remain unproven under the no-build constraint. Do not merge/archive or label runtime requirements passed until an explicitly permitted execution environment supplies evidence.
2. **C2 — End-to-end report recovery is not established.** No approved reconciliation/application runtime test generated and compared actual report downloads from both entry points. SQL repair success and the mock image cannot substitute for that acceptance check. Production repair itself remains separately unauthorized.

### WARNING
1. **Maintenance lock footprint:** apply briefly locks ownership, journal, source evidence and discovered reporting-reference tables. Tests establish correctness but do not establish production-size latency or contention. Use the documented maintenance window and retain timeout/deadlock guards; do not automatically run this tooling during deployment.

### SUGGESTION
1. Track event identity semantics for unknown/non-enrollment event types as a separate contract-hardening change. Their existing behavior was intentionally preserved to avoid broadening this fix.

## Handoff

Proceed only with the requested **single draft backend PR** and truthful unchecked runtime gates. Keep the change active in OpenSpec. After explicit authorization resolves C1 and C2, re-run `sdd-verify`; archive only when the required gates pass. Current `verify.yml` targets `main`/`release/**`, so opening a PR to `develop` does not itself execute Java validation.

## Post-verification delivery update

The orchestrator accepted artifact task 5.6 and completed delivery tasks 6.1-6.4: draft PR [#422](https://github.com/111067-Paz/gamified-learning-backoffice/pull/422), targeting develop, linked to approved issue #421, with exactly one type label (type:bug) and size:exception. The original verification snapshot above remains an audit record; current task completion is 29/31. Tasks 5.4 and 5.5 remain open. Two Markdown hard-break trailing spaces found by staged diff validation were removed; no production source/SQL logic changed after verification. The verdict remains BLOCKED for merge/archive.
