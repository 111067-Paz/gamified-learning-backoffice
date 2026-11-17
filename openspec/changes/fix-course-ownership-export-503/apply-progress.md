# Apply progress: Course ownership export 503

## Delivery and ownership
- Issue: #421; branch: `fix/report-export-course-ownership`, based on `origin/develop` at `fe7394bfaa`.
- Requester explicitly approved the scoped backend correction, automatic SDD, OpenSpec persistence and one PR over 400 lines (`size:exception`).
- Original sprint assignment records US-08/T2a consumer ownership under teammate and integration review under teammate. This issue is the separately requested corrective work; no other assignments or Taiga states were changed. Independent verification is delegated to an agent that does not implement production files; human ownership review is still required before merge.
- `apply_consumer` owns consumer/resolver source and unit tests. `apply_reconciliation` owns entity/schema/operator tooling and associated tests. `verify_change` owns independent verification. The orchestrator merges progress and handles commits/PR only.
- Production services and databases are not modified by implementation or test runs. Operational repair requires separate explicit approval.

## Strict TDD Cycle Evidence

Strict TDD remains enabled. Java compilation and builds are forbidden by project instructions. Existing target bytecode is stale and cannot validate changed sources. No fallback to standard mode or claim of executable Java RED/GREEN is permitted. A draft PR will preserve this unresolved verification gate.

| Work unit | Tests written first / RED | GREEN | REFACTOR | Status |
|---|---|---|---|---|
| Enrollment identity and consumer | Resolver/consumer tests authored first; resolver production file was absent. No executable RED claimed. | Source implemented; Java execution BLOCKED | Static review only; no runtime claim | Source complete, verification open |
| Logical invalidation ORM | Repository regression tests authored before invalidation setters existed; no executable RED claimed. | Source implemented; Java execution BLOCKED | Static review only | Source complete, verification open |
| SQL reconciliation | Fixture suite authored before migration/scripts; initial run failed at setup because V181 was absent (not a behavioral baseline). | Final 22/22 actual-script PostgreSQL tests passed; independent full20 plus final preview3 passed | Guard improvements followed by full reruns | SQL checks passed; overall strict TDD still incomplete |

## Verification policy
- Static checks and executed SQL fixtures will be reported separately from Java runtime checks.
- No application build, local deployment or production repair is authorized.
- Do not archive this SDD change or mark the PR ready while executable Java verification remains open.

## Consumer implementation evidence
- Tasks 2.1-2.5 have source changes and test coverage authored in `CourseEventIdentityResolverTest` and `CourseEventConsumerTest`; task 2.6 records the unresolved Java execution gate here.
- Official enrollment payload fields determine the cohort; the Kafka key is checked against enrollment identity before ownership registration or deduplication. Non-enrollment legacy flows and audit transaction boundaries remain unchanged.
- Independent review found a parser-precedence mismatch: `RosterEnrollmentParser` reads `courseCohortId` before `course_cohort_id`. The resolver now rejects a present conflicting or malformed priority alias. Later generic fields (`courseId`, `course_id`, `id_course`) are not treated as equivalent aliases: with a valid canonical cohort they do not win projection selection and may legitimately name another identifier.
- Independent review also found padded canonical identifiers could be persisted differently from projection trimming. Edge-padded canonical identifiers and priority aliases are rejected; regression tests were added before those source fixes.
- `git diff --check` passed for the source changes. No Maven, compiler, Java test execution, coverage measurement, deployment or production operation was performed.

## Reconciliation implementation and executable evidence
- Tasks 3.1-3.4 and 4.1-4.6 have implementation sources: schema-only V181, entity-wide ORM invalidation, a retained repair journal, explicit manifest, read-only preview, guarded apply/rollback and the operations runbook. Native insertion remains conflict-safe and cannot reactivate the retained invalidated primary key.
- The migration changes schema only; no production repair or automatic data backfill is included. Journal access inherited through existing default privileges is explicitly revoked from the restricted reporting role and PUBLIC.
- SQL fixtures were authored first and execute the actual operator scripts, not a replacement implementation. Command: `python -B docs/operations/course-ownership-reconciliation/tests/test_reconciliation.py`.
- Implementer final run: 22 tests passed in 75.918 seconds, exit 0. Independent verifier full run: 20 tests passed in 66.013 seconds before the final test-only additions; independently reran all 3 final preview cases in 32.554 seconds, exit 0. Production SQL did not change between these runs. Every run used a uniquely named disposable local PostgreSQL 16 container, no published ports or image builds, with cleanup.
- Cases include schema-only upgrade, read-only preview, approved apply, exact replay, guarded rollback/replay, concurrent identical apply, atomic batch failure, source/type/tenant/time/owner conflicts, ambiguous evidence, legitimate references, alias conflicts, approval/Courses-attestation requirements, replacement overlap, journal privileges and rejection under limited FORCE RLS visibility.
- Java repository tests for `findById`, `findAll`, `findAllById`, export discovery and insertion conflicts are authored but unexecuted. SQL behavior does not prove Hibernate filtering or real PDF correctness.
- Runtime Java/coverage and actual report comparison remain open gates (tasks 5.4-5.5). The branch must be delivered as a draft PR and must not be archived or represented as production recovery.

## Delivery handoff
- Draft backend PR: https://github.com/111067-Paz/gamified-learning-backoffice/pull/422, targeting develop and closing issue #421 on merge.
- Implementation committed as f0d6b137f7. The single-PR size exception is recorded and labeled.
- Staged diff validation detected two Markdown hard-break trailing spaces in the new verification document; they were removed mechanically and git diff --cached --check then passed before commit. No implementation logic changed after final verification.
- Source/SQL work delivered; Java/TDD/ORM/coverage and real report validation remain blocked/unexecuted. No application build, deployment or production repair was performed.
