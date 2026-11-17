# Tasks: Course ownership correction and export recovery

Issue: #421. Artifact store: `openspec`. Execution mode: automatic. No production repair execution is authorized.

## Review Workload Forecast

| Field | Value |
|---|---|
| Estimated changed lines | 700-1300, including tests, SQL tooling and SDD/runbook artifacts |
| 400-line budget risk | High |
| Chained PRs recommended | No: requester explicitly approved one backend PR over 400 lines |
| Suggested split | Work-unit commits within one backend PR to `develop` |
| Delivery strategy | exception-ok |
| Chain strategy | size-exception |
| Decision needed before apply | No |

Decision needed before apply: No
Chained PRs recommended: No
Chain strategy: size-exception
400-line budget risk: High

### Suggested work units

| Unit | Deliverable | PR | Boundary |
|---|---|---|---|
| 1 | Event-aware ownership prevention, regression tests and diagnostics | Single backend PR | Consumer/resolver/test files |
| 2 | Logical invalidation, journal, guarded operator tools and fixtures | Same PR | Entity/schema/repository tests/operations tooling |
| 3 | Independent verification evidence and rollout instructions | Same PR | SDD verification and runbook; no production execution |

## Phase 1: Contract and preparation

- [x] 1.1 Record the confirmed enrollment-key root cause and rollback scope in `proposal.md`; link issue #421.
- [x] 1.2 Specify event identity, isolation, reconciliation and verification gates in `specs/course-ownership-integrity/spec.md`.
- [x] 1.3 Record the technical design, alternatives, repository-wide ownership visibility impact and schema-only rollout in `design.md`.
- [x] 1.4 Record single-PR `size:exception`, current V180 migration maximum and the no-build/strict-TDD verification conflict.
- [x] 1.5 Before edits, confirm the consumer change stays within the explicitly requested US-08/T2a fix; record original ownership/reviewer coordination rather than changing other task assignments or Taiga states.

## Phase 2: Prevent new contamination

- [x] 2.1 Write consumer/resolver regressions before implementation: enrolled and unenrolled event keys differ from payload cohort; verify only the cohort is registered.
- [x] 2.2 Write rejection cases before implementation: missing/null/blank/nontext identity, non-object payload, wrong enrollment key, identical enrollment/cohort identities and foreign cohort owner; verify no ownership write or idempotency reservation.
- [x] 2.3 Implement a small enrollment-aware identity resolver and call it before `CourseOrganizationGuard.registerCourse` in `CourseEventConsumer`; use canonical contract fields, no fallback to enrollment key.
- [x] 2.4 Preserve organization resolution, legacy non-enrollment keys, catalog skip, duplicate processing, feature flags and audit transaction boundaries; retain unknown-event behavior as documented out of scope.
- [x] 2.5 Add scoped event-identity/outcome diagnostics using existing logging conventions without personal data, tokens or full payloads.
- [x] 2.6 Capture source-review evidence and a strict-TDD cycle table in apply progress; mark Java RED/GREEN and baseline execution BLOCKED until actually executable, not passed from stale classes.

## Phase 3: Retain and hide invalid associations consistently

- [x] 3.1 Write repository regression scenarios first for active versus invalidated ownership: `findById`, `findAll`, `findAllById`, organization discovery JPQL and conflict-safe native insertion.
- [x] 3.2 Recheck migration numbering, then add a new schema-only migration for invalidation metadata and a repair journal; do not alter applied migrations or repair existing rows automatically.
- [x] 3.3 Map invalidation metadata on `CourseOrganization` and apply the established entity SQL restriction so all normal ORM readers consistently exclude invalidated rows.
- [x] 3.4 Ensure ordinary native ownership insertion cannot overwrite/reactivate a quarantined primary key and review journal privileges/RLS against existing repository conventions.

## Phase 4: Operator-only repair tooling

- [x] 4.1 Add read-only candidate preview with retained source event, enrollment/cohort pair, organization and original registration timestamp; expose ambiguous/conflicting candidates.
- [x] 4.2 Define the explicit approved manifest, batch identity and authoritative Courses confirmation requirements in the operations runbook.
- [x] 4.3 Implement atomic apply: serialize/lock, validate exact source evidence and original state, reject collisions/conflicts/ambiguity, ensure correct cohort ownership, journal original state and invalidate only approved rows.
- [x] 4.4 Implement identical-batch idempotency and reject incompatible reuse; no hard delete, bulk identifier rewrite or automatic production action.
- [x] 4.5 Implement guarded batch rollback with restoration evidence; preserve journal history and correct cohort associations, reject diverged state, make repeated rollback safe.
- [x] 4.6 Document deployment order, approval checkpoints, read-only preview, operator execution, expected outcomes and rollback limitations in `docs/operations/course-ownership-reconciliation/`.

## Phase 5: Verification

- [x] 5.1 Write isolated PostgreSQL fixtures before operator implementation for valid repair, replay, rollback, wrong organization, stale timestamps, wrong event, ambiguity, conflicting owner and fail-atomic behavior.
- [x] 5.2 Execute the SQL fixture suite only against disposable local PostgreSQL using an existing image, with no Docker build or production connection; retain commands/results and clean up only the created container.
- [x] 5.3 Independently review code, SQL, schema access and requirements coverage; run non-build static checks such as `git diff --check`.
- [ ] 5.4 Execute Java unit/repository/export regressions and obtain baseline/RED/GREEN/coverage evidence when an explicitly permitted source-valid runner is available. **BLOCKED by the current no-build rule; do not mark complete without evidence.**
- [ ] 5.5 Verify actual report content/download from both entry points in an authorized test environment after approved repair. No PDF equivalence claim may be based only on the mock image or stale classes.
- [x] 5.6 Write `verify-report.md` with PASS/FAIL/BLOCKED per gate and unresolved risks. Do not archive while required Java/runtime gates remain open.

## Phase 6: Delivery

- [x] 6.1 Create Spanish Conventional Commits by work unit, keeping tests/docs with behavior; no AI attribution or `Co-Authored-By`.
- [x] 6.2 Open one backend PR to `develop`, linking `Closes #421`, exactly one `type:*` label, and explicit size-exception approval.
- [x] 6.3 Keep the PR **draft** while Java/runtime verification is blocked; do not imply current `verify.yml` runs automatically for `develop`.
- [x] 6.4 Report the PR URL, completed checks, pending gates and the fact that production reconciliation was not executed.

## Execution notes

- Workers own disjoint files; do not overwrite other agents' changes or the newly merged audit work.
- The current design uses V181 as the next migration after observed V180; numbering must be checked again at implementation time.
- The root cause fix is independent of the verifier's secondary 404 code mismatch; broad 404 suppression is out of scope.
- Original sprint assignment places US-08/T2a consumer work with teammate and ingestion integration tests with teammate. Scope is the requester-approved correction; coordination/review must be explicit rather than silently reassigning unrelated work.
- SQL-only execution does not prove Hibernate SQL restriction behavior; repository integration and Java validation remain separate gates.

## Implementation evidence

Checked source tasks mean authored/reviewed implementation, not executed Java validation. Task 5.4 remains blocked and 5.5 remains unexecuted. Final SQL fixtures passed 22/22 (75.918s implementer); independent validation passed the prior full20 (66.013s) and all3 final preview assertions (32.554s), with production SQL unchanged. See apply-progress.md and verify-report.md for the strict-TDD limitations and gate matrix.

## Delivery

- Draft PR: https://github.com/111067-Paz/gamified-learning-backoffice/pull/422 (base develop; Closes #421).
- Initial implementation commit: f0d6b137f7, Spanish Conventional Commit without attribution.
- Labels: type:bug and size:exception. One backend PR, no frontend change.
- Runtime tasks 5.4 and 5.5 remain open; no merge/archive or production repair claimed.
