# Verification: Strict cohort-resource 404 classification

**Issue:** #426 · **Base:** `c0b96ed3c0` · **Mode:** Strict TDD
**Verdict:** **BLOCKED for merge/archive; draft PR only.**
**Findings:** 1 CRITICAL verification gate, 2 operational WARNINGS, 0 unresolved source defects detected in independent review.

## Completeness and scope

At the verification snapshot, **11 of 16 tasks were checked**. Task 3.5 is satisfied by this report and apply-progress, pending the orchestrator's checkbox update. Task 3.3 (executable Java validation) and delivery tasks 4.1-4.3 remain open at this snapshot.

The approved proposal, specification, design, tasks and apply-progress were read from OpenSpec. Required Engram searches for this change's spec/tasks/apply-progress returned no memories; OpenSpec is the active authoritative backend. The implementation modifies only `CohortCourseOrganizationVerifier.java` and its focused test class, plus SDD artifacts. It does not alter ownership repair tooling, schema, authorization, frontend or PDF rendering.

## Current evidence, not a recovery claim

The orchestrator's recorded live evidence identifies the latest correlated request as **2026-11-18T00:25:54Z**, request ID `50c4e269-f64b-4ba2-a27c-dd5ca1caf985`: backend **503 in 20ms**, following the structured Courses 404 for an enrollment ID queried as a cohort. The earlier **431ms** request at `00:10:36Z` is historical evidence, not the latency of the latest request. Neither observation establishes a timeout or proves this unexecuted patch works.

Read-only authoritative checks recorded by the orchestrator found 290 contaminated mappings referencing enrollments and 24 existing same-organization cohorts; the other 29 mapped IDs are real cohorts, three inactive. These checks do not authorize repair or prove absence of reporting references. V181 is deployed, but no invalidations or repair journal entries were applied. Full report recovery is not established.

## Executed checks and restrictions

| Check | Evidence | Result |
|---|---|---|
| Diff whitespace | `git diff --check` | Passed, exit 0 |
| Source scope | `git diff --name-only` | Only verifier and verifier tests among tracked source files |
| Java reconciliation suite preserved | `git diff --exit-code origin/develop -- src/test/java/ar/edu/utn/frc/tup/p4/reporting/repositories/CourseOwnershipReconciliationScriptsIntegrationTest.java` | Passed, exit 0; unchanged |
| Repair tooling/schema preserved | Same diff check for `docs/operations/course-ownership-reconciliation` and V181 | Passed, exit 0; unchanged |
| Python runner absent | `Test-Path docs/operations/course-ownership-reconciliation/tests/test_reconciliation.py` | False; not reintroduced |
| Line-length source inspection | Compared changed Java files with configured 140-character threshold and ignored import/URL patterns | No violation found; not a Checkstyle execution claim |
| Build/compilation | Not executed: prohibited | BLOCKED, not a failed build result |
| Focused Java tests | Not executed: no source-valid runner permitted under no-build rule | UNVERIFIED |
| Coverage, PMD, Checkstyle | No runtime tool execution | Unverified; no percentage/lint-pass claim |
| Deployment, data repair, real PDF download | Not performed | UNVERIFIED / separately unauthorized |

**No tests were executed for this patch.** Old SQL/Python results and stale compiled classes are not evidence for this Java change.

## Strict TDD and assertion review

`apply-progress.md` contains a TDD cycle table. The implementer recorded test-only source authoring before the classifier changes; executable RED, baseline, GREEN and refactor safety remain **blocked**, not passed. Strict TDD is incomplete and was not silently replaced with Standard Mode.

The affected test class contains **25 authored test methods, eight newly added**, with additional parameterized cases. It is tagged `unit` by the repository but uses a local WireMock HTTP boundary; this is adapter/component-style verification, not an end-to-end report test. None of the 25 methods or parameterized invocations was executed in this task.

New assertions exercise production verifier calls, check retained valid IDs or specific exception contracts, verify 401 token invalidation, check requested configured paths, and require an actual omission warning without resource IDs or tokens. Empty-result assertions have companion non-empty discovery tests. No tautologies or unguarded assertion loops were found. Source assertion quality does not substitute for runtime proof.

### Changed-file coverage

| Production file | Line/branch coverage | Status |
|---|---|---|
| `CohortCourseOrganizationVerifier.java` | Not measured | Java verification gate open |

## Spec compliance matrix

All Java rows below are **UNVERIFIED**, even where source and tests match the requirement. Behavioral compliance is not established merely by authored code.

| Scenario | Source/test evidence | Result |
|---|---|---|
| Existing dedicated error remains supported | Existing dedicated-code tests; legacy parsing/code branch retained before the new classifier | UNVERIFIED Java |
| Observed response matches requested cohort | `readOrganizationCourses_standardCohortNotFound_keepsAvailableCourses` | UNVERIFIED Java |
| Response names another cohort/resource | Method-source negatives include wrong ID/path, prefix/suffix, query, fragment, absolute and encoded variants; positive configured-path and Gateway-prefix tests | UNVERIFIED Java |
| Signature incomplete/contradictory | Missing/mistyped field generator plus duplicate-field/trailing-document cases; local strict parser | UNVERIFIED Java |
| Non-404 response copies signature | `readOrganizationCourses_standardBodyWithOtherStatus_throwsUnavailable` | UNVERIFIED Java |
| Embedded status coerces/overflows | Negatives for string `404`, floating `404.0`, overflow integer and wrong integer; integral/range/exact checks in source | UNVERIFIED Java |
| Generic Gateway 404 | Existing `readOrganizationCourses_gatewayNotFound_throwsUnavailable`; incomplete/wrong-signature cases | UNVERIFIED Java |
| Malformed/non-object body | Method-source invalid JSON, empty, null, array, scalar and boolean cases | UNVERIFIED Java |
| Dependency/authentication failure | Existing service/token/reset cases; new non-404/401 invalidation and `readOrganizationCourses_timeout_throwsUnavailable` | UNVERIFIED Java |
| Discovery has absent and available resources | Mixed discovery test retains the valid resource; unmatched failure still propagates | UNVERIFIED Java |
| Explicit unavailable selection | `requireAllInOrganization_standardCohortNotFound_throwsMismatch` verifies existing 403/code | UNVERIFIED Java |
| Omission is observable and safe | `readOrganizationCourses_standardAbsence_logsOmissionCounts`; bounded WARN summary and classification DEBUG | UNVERIFIED Java |
| Delivery without production repair | Apply-progress, design and scope retain repair/latency limits; no operational changes in diff | COMPLIANT artifact/scope policy only |
| Java execution prohibited | Runtime gate remains open, no test/build/coverage claim, draft PR required | COMPLIANT artifact policy only |

**Compliance:** 12 runtime scenarios unverified; two artifact/scope scenarios established. There is no Java behavioral PASS.

## Independent structural review

- Transport HTTP 404 is required before absence classification. The existing dedicated-code branch retains its prior compatibility behavior.
- The standard branch requires the exact code, detail, type and requested instance, plus an integral embedded status representable as Java `int` and exactly 404. It does not rely on suffix matches, `asInt` coercion or response-supplied identity.
- An invocation-local `AtomicReference` captures `URI.getRawPath()` from the actual request builder, including configured base/cohort paths and Gateway path prefixes. Query parameters are intentionally excluded. The matcher fails closed without a path; absolute/query/fragment/alternative-encoded instances do not equal that raw resource path.
- The additional parser is local to the standard branch. Duplicate detection and trailing-token rejection do not mutate global mapper settings or tighten the legacy dedicated-code branch. Parser/runtime semantics are covered by authored tests but remain unexecuted.
- Discovery keeps existing optional-absence semantics and now emits a bounded warning with counts. Explicit selection still rejects recognized absence through the existing mismatch contract. An unrecognized failure still throws rather than returning a partial discovery list.
- Token invalidation on 401, service-token failures, non-404 errors and existing success mapping are preserved. No full response, token, authorization header, resource identifier or personal data is added to logs; global TRACE is not enabled.
- The current Java reconciliation test suite and prior fixes remain untouched. Python is already absent from the baseline and was not removed or reintroduced by this patch.

## Findings

### CRITICAL verification gate
1. **Source-valid Java execution remains blocked.** The new classifier, URI snapshot, strict parser, regressions and timeout/log assertions have not been compiled or executed. Baseline/RED/GREEN and coverage cannot be approved. Keep the PR draft and do not archive until explicitly permitted runtime evidence is recorded.

### Operational WARNINGS
1. **Data reconciliation is still pending.** Recognizing a resource-level 404 does not repair 290 known contaminated mappings, approve their invalidation or activate inactive cohorts. Their separate evidence/approval procedure remains necessary. This patch must not be described as complete report recovery.
2. **Sequential discovery latency is unchanged.** Before repair, hundreds of unnecessary HTTP lookups remain possible; even after repair, latency must be measured against Gateway limits. The observed 20ms/431ms failures were classification failures, not measurements proving or disproving future enumeration timeouts. Do not advise blind retries after an outcome-unknown timeout.

## Handoff

Proceed only with a truthful **draft backend PR** linked to #426. After an explicitly permitted Java run, re-run focused verification and record actual results. After separately approved repair, validate report content/download and latency in an authorized environment. Do not claim production restoration or archive this change on static review alone.

## Delivery update
The orchestrator accepted the report and published draft PR [#427](https://github.com/111067-Paz/gamified-learning-backoffice/pull/427), implementation commit21202a69f5, to develop with type:bug and size:exception. Source logic did not change after this independent review. The runtime gate and operational warnings remain open; no production recovery is claimed.
