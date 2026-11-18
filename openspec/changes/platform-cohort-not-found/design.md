# Design: Strict cohort-resource 404 recognition

## Scope and current baseline
Issue #426 targets the verifier boundary on `origin/develop` commit `c0b96ed3c0`. The ownership prevention/reconciliation changes are already merged, including review commits `5a8f9ade37` and `4286fd512e`. The Python runner is already absent; the Java `CourseOwnershipReconciliationScriptsIntegrationTest` remains unchanged by this patch.

Current `findCohort` returns empty only for HTTP 404 plus `COURSE_COHORT_NOT_FOUND`. Current discovery omits empty lookups; explicit selection converts them to the existing organization mismatch error. Preserve that distinction rather than altering the two report pipelines.

## Decisions and alternatives

| Decision | Selected | Alternative and tradeoff |
|---|---|---|
| Standard response recognition | Match the full observed signature: transport 404, `NOT_FOUND`, exact detail/type, integral JSON status representable as Java `int` and exactly 404, exact configured resource path for the requested ID. Reject string/floating-point status and overflow before integer conversion. | Accepting all `NOT_FOUND` or all 404 responses would hide missing Gateway routes and incomplete discovery. |
| Request identity | Pass/derive the expected resource path from the request configuration and the exact requested course ID. | Trusting response `instance` or suffix matching could classify another resource's error as a valid absence. |
| Backward compatibility | Keep the current dedicated-code branch unchanged; add the conservative standard branch. | Tightening the legacy dedicated response schema would be an unrelated compatibility change. |
| Caller behavior | Keep empty lookup semantics; discovery omits recognized absence and explicit selection still rejects it. | A global skip in all callers would silently change explicit client selections. |
| Diagnostics | Add scoped classification/omission diagnostics using existing correlation, no payload/token/PII dump. | Global TRACE or HTTP wire logging risks credentials and excessive production noise. |

## Flow

```text
Courses lookup for configured cohort path + requested ID
  -> success: existing mapping
  -> HTTP 404:
       dedicated code? -> existing absent result
       complete standard signature + exact requested instance? -> absent result
       otherwise -> existing dependency failure
  -> other failure -> existing failure/token policy

absent result -> discovery: observable omission
              -> explicit selection: existing mismatch rejection
```

## Implementation boundary
- Modify only `CohortCourseOrganizationVerifier` and its focused tests unless static review proves a necessary supporting change.
- Keep small parsing/classification helpers; require an object body and explicit type checks instead of coercing strings/numbers.
- Build the expected instance from the same configured base/cohort request identity; document whether query parameters are intentionally excluded from the resource path. Recognition requires exact equality, not substring/suffix matching.
- Preserve `401` service-token invalidation, error codes, mapping, authorization and all non-error report behavior.
- Do not change the producer contract, reclassify courses as base courses or modify reconciliation scripts/data.

## Verification
Author focused regressions before implementation for the observed standard response, dedicated-code compatibility, mixed discovery, explicit-selection rejection, different instance/ID/type/detail/status/code, wrong JSON field types, malformed/non-object bodies, generic routing 404 and existing dependency failures. Embedded status negatives include string `"404"`, floating-point `404.0` and huge integral values that cannot convert to Java `int`; never classify using coercion or truncation. Inspect configured-path handling so path matching cannot accept unrelated resources.

No builds/compilation are allowed. Record source-first test authoring and static review separately from unexecuted runtime evidence. Keep the PR draft until permitted Java execution and required gates are recorded; do not reuse historical Python or stale class results.

## Operational limits and rollback
This is classification compatibility, not a production repair. The confirmed 290 enrollment-ID mappings are still pending explicit reconciliation; real inactive cohorts also return recognized absence. Sequential per-resource discovery may still exceed Gateway latency budgets. Measure after approved repair rather than promise full restoration. Revert this code patch independently; it creates no schema/data changes and does not activate cohorts.
