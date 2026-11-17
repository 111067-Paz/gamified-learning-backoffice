# Design: Event-aware course ownership and controlled reconciliation

## Technical approach

Implement the approved proposal in one backend PR (`size:exception`). Prevent enrollment keys from entering the ownership registry, then provide explicit operator tooling to invalidate proven contamination without deleting historical data. Keep report rendering, Settings requests, authorization and Courses HTTP contracts unchanged.

The inspected base is `fe7394bfaa`. `CourseEventConsumer.processCourseEvent` currently registers `record.key()` before payload-specific validation. Existing enrollment projection already extracts `course_cohort_id`; generic `EventCourseResolver` is not a suitable boundary validator because it accepts numeric identifiers and ambiguous aliases.

## Architecture decisions

| Decision | Selected approach and rationale | Rejected alternative / tradeoff |
|---|---|---|
| Event identity | Small event-aware resolver validates enrollment payloads before ownership writes; return the cohort, while validating Kafka key against enrollment ID. Preserve all existing non-enrollment paths, including lifecycle, survey and legacy behavior. | Universal key registration caused the enrollment incident; generic recursive field extraction can choose an unrelated ID. A new global allowlist could reject uninventoried events and is outside this correction. |
| Transaction boundaries | Invoke identity validation inside the existing ingestion transaction before `registerCourse`; preserve audit prefetch and isolated archive-audit transactions. Reject invalid identities through existing failure/DLT recording before dedup reservation. | Reordering the entire audit pipeline risks breaking recently merged guarantees. |
| Historical repair | Add logical invalidation to ownership plus an append-preserving repair journal. Use entity `@SQLRestriction("invalidated_at IS NULL")`, following `Alert`'s existing pattern, so ORM ownership readers fail closed consistently. | Export-only filtering leaves invalid ownership usable by access guards and refreshers; hard deletion violates policy. Entity-wide filtering requires repository regression coverage. |
| Operational boundary | Ship manual preview/apply/rollback SQL; deployment migration changes schema only. | Automatic backfill cannot establish whether a suspicious ID is also a legitimate cohort. |
| HTTP errors | Retain conservative verifier behavior and repair the bad input. | Broadly skipping `NOT_FOUND` hides routing failures and incomplete reports. |

## Data flow

```text
Courses event -> trusted organization -> event-specific identity validation
             -> register cohort owner -> existing audit/dedup/projection

operator-approved evidence -> locked reconciliation -> journal + invalidation
                                                   -> existing export discovery
                                                   -> Courses -> existing PDF
```

For enrollment events, require textual nonblank official identifiers, distinct enrollment/cohort IDs, compatible organization and `record.key == enrollment_id`; never fall back to the key when the cohort is missing. Explicitly supported aliases must agree. Do not impose new UUID restrictions or identity-policy changes on non-enrollment paths. Unknown event identity semantics remain a documented follow-up risk, not a new rejection rule in this PR.

## File changes

| Path (relative to repository root) | Change |
|---|---|
| `src/main/java/ar/edu/utn/frc/tup/p4/reporting/consumers/CourseEventConsumer.java` | Use validated identity; preserve existing transaction/audit behavior; scoped diagnostics. |
| Same package, event-identity resolver | Add focused validation, not a general event framework. |
| `src/main/java/ar/edu/utn/frc/tup/p4/reporting/entities/CourseOrganization.java` | Map invalidation and restrict active ownership reads. |
| `src/main/resources/db/migration/V181__course_organization_invalidation.sql` | Schema-only invalidation metadata and repair journal; recheck version before implementation. Current maximum is V180. |
| `docs/operations/course-ownership-reconciliation/` | Preview/apply/rollback SQL and runbook. |
| Corresponding consumer, repository, migration and export tests | Regression and failure-path coverage. |

## Reconciliation contract

An explicit approved manifest names organization, bad ID, expected original registration timestamp, correct cohort, source event and repair batch. Require trusted enrollment-event evidence, unique same-organization resolution and independent Courses attestation that the correct cohort exists and the bad ID is not a legitimate cohort. Ambiguity aborts the batch.

Serialize apply/rollback runs, lock affected ownership rows, revalidate expected state and reject conflicting owners. Insert missing correct associations with first-owner semantics, then verify ownership. Journal batch/operator, evidence, original state and operation timestamps atomically with invalidation. Repeated apply is an idempotent no-op only for the identical accepted state. Rollback restores only journal-matched unchanged rows and records restoration; it never deletes newly established correct associations or rewrites events/metrics. Review reporting-role default privileges/RLS for the new journal; ordinary users must not obtain cross-organization evidence.

## Testing and rollout

- Unit: enrollment key differs from cohort; missing/contradictory fields, wrong key, wrong organization, duplicates, lifecycle and audit preservation.
- PostgreSQL: schema upgrade, approved apply/reapply/rollback, conflict/concurrency rejection and journal preservation. ORM tests cover `findById`, `findAll`, `findAllById`, export discovery and native-insert conflict behavior.
- Export: the incident fixture no longer discovers invalidated enrollment IDs; Settings behavior and permission isolation remain unchanged.
- Deploy prevention first, approve preview separately, then execute repair and compare actual reports. No production repair is authorized by this PR.

Strict TDD remains incomplete while Java compilation/builds are forbidden. SQL-only checks may run against disposable PostgreSQL without compiling Java. Do not claim RED/GREEN, coverage or PDF equivalence from stale classes; keep the PR draft until executable Java gates are satisfied. No additional architectural decision is pending.
