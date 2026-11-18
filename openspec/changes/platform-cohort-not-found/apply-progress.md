# Apply progress: Exact cohort-resource classification

## Source baseline and ownership
- Issue #426; branch `fix/platform-export-cohort-not-found`, based on merged `c0b96ed3c0`.
- The baseline includes review commits `4286fd512e` and `5a8f9ade37`, unlike the old local implementation branch. Python was already removed and replaced by Java integration coverage; this change does not reintroduce it or claim its removal.
- The implementation agent owns only the verifier and its tests. Independent verification is assigned to another agent. The orchestrator owns SDD progress and delivery metadata.

## Live incident evidence
- Latest correlated request: `2026-11-18T00:25:54Z`, request ID `50c4e269-f64b-4ba2-a27c-dd5ca1caf985`, backend 503 in 20ms. Courses returned standard structured 404 for enrollment `02f49488-634e-461b-b986-de4127583823` queried as a cohort. This is not a measured timeout.
- Authoritative read-only checks found all 290 candidate IDs exist as enrollments, none as cohort/base-course IDs, and all pairings agree with 24 existing same-organization cohorts. Of the other 29 active ownership mappings, all identify real cohorts and three cohorts are inactive. These checks are not operator repair approval and do not establish that every candidate is free of legitimate reporting references.
- The deployed V181 is schema-only; repair journal and invalidation counts remain zero. No production change is performed here.

## Strict TDD cycle evidence
| Tasks | RED | GREEN | Refactor |
|---|---|---|---|
| 2.1-2.3 | Regression sources authored first; implementer recorded test-only diff of 194 lines and zero production lines. Executable RED not claimed. | BLOCKED: Java compilation/builds forbidden. | Source review only. |
| 2.4-2.5 | Classifier implementation follows those regression sources. Additional timeout coverage was added for the unchanged catch path. | Source implemented, not executed. | Narrow helpers and local reader; no global mapper/dependency changes. |

## Implemented sources and permitted checks
- Standard resource matching requires exact code, type, detail, integral status and instance path captured from the actual configured request URI. The standard branch rejects duplicate keys and trailing JSON content. The valid dedicated-code branch stays compatible.
- Discovery omission and explicit-selection rejection retain their existing distinction. WARN reports omitted counts; DEBUG classifies without IDs, payloads or tokens. No global TRACE is enabled.
- Tests cover the full signature, field/root types, integer overflow, missing data, wrong paths/IDs, absolute/query/fragment instances, configured prefixes, explicit selection, non-404 failures, 401 invalidation and timeout behavior.
- `git diff --check` and line-length inspection passed. No Java test, application build, SQL repair, deployment or end-to-end PDF run is claimed.

## Operational limits
- This source patch alone does not establish report recovery. Correct historical ownership through separately approved reconciliation; do not simply sweep all candidates or skip arbitrary errors.
- Sequential enumeration still exists. Without repair, 290 unnecessary requests could cause a Gateway timeout; after a timeout a job might finish later, so do not instruct callers to retry blindly.
- Keep the PR draft and the SDD change unarchived until source-valid Java and authorized report checks pass. Historical Python/SQL results do not validate this new Java classifier.

## Delivery
- Sources committed as21202a69f5 and published in draft backend PR https://github.com/111067-Paz/gamified-learning-backoffice/pull/427 to develop.
- No deployment/data repair performed. Java execution remains blocked; do not archive or declare incident recovery.
