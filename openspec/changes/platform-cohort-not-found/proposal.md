# Proposal: Recognize unavailable cohort resources without hiding routing failures

## Intent and evidence
Follow up issue #421/PR #422 with the verified secondary contract mismatch. Deployed image `c0b96ed3c0` and schema V181 are current. A request at 2026-11-18T00:10:36Z returned backend 503 in 431ms after Courses answered a structured 404 `NOT_FOUND`, detail `Course Cohort not found`, instance `/api/course/course-cohorts/{id}` and type `https://tpi.utn.frc/errors/resource-not-found`.

Read-only authoritative database checks found 290 contaminated ownership IDs are enrollments, not cohorts or base courses, and their cohort references match Courses. They map to 24 existing same-organization cohorts. The other 29 ownership IDs are real same-organization cohorts, three inactive. Current Courses source uses `findByIdAndActiveTrue`; repairing enrollment contamination alone will not address resource errors for inactive cohorts.

## Scope
- Recognize the observed standard cohort-resource ProblemDetail only with strict matching of its resource signature and requested path/identifier. Preserve the existing dedicated-code contract.
- Continue the existing platform-discovery behavior for unavailable resources with observable diagnostics. Explicit client selections remain rejected; routing/Gateway/ambiguous errors remain unavailable.
- Add negative and regression tests; do not claim executable Java results without compilation permission.
- Preserve the current Java reconciliation test suite. The Python runner was already removed by review commits `5a8f9ade37`/`4286fd512e` present in `c0b96ed3c0`; its removal is not a new task in this change.

## Capabilities
### New capabilities
- `cohort-resource-error-classification`: distinguish a recognized unavailable cohort resource from generic routing/dependency failures.
### Modified capabilities
- None: no main OpenSpec capability is present in the current merged base.

## Out of scope
No production repair, activation of cohorts, broad 404 skipping, frontend/PDF/permission changes, automatic ownership invalidation or unrelated refactoring. No claim that this patch alone restores the report: 290 bad mappings still require an explicitly approved reconciliation, and sequential enumeration latency must be measured after that repair.

## Approach and rollback
Add a conservative secondary classifier at the existing verifier boundary using the request identity and observed structured response fields. Reject incomplete or contradictory responses. Preserve dedicated-code behavior, token invalidation and current service boundaries. Do not reintroduce Python or alter the existing Java reconciliation suite. Revert the patch independently of production data; no data changes are part of this delivery.

## Delivery and acceptance
Automatic SDD, OpenSpec, one backend draft PR linked to issue #426. Tests must cover recognized unavailable resources, explicit selection rejection, wrong instance/ID/type/status/detail, generic Gateway 404, malformed JSON and real dependency failures. Maintain no-build restriction and record runtime gates. Require separate explicit approval before any production reconciliation.
