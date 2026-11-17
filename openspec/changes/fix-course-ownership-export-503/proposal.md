# Proposal: Correct course ownership registration and export 503

## Intent
Stop registering enrollment partition keys as course identifiers and restore platform organization exports without hiding missing data. The requester approved automatic SDD, file-based artifacts and one backend PR with a size exception.

## Evidence
- `CourseEventConsumer` registers `record.key()` as ownership for every Courses event.
- The published contract uses `enrollment_id` as the partition key for enrollment events and `course_cohort_id` in their payload.
- Read-only server inspection matched a published enrollment event, its erroneous ownership row, an existing enrollment and its different active cohort. Platform export queried that enrollment as a cohort and returned 503 after a real 404.
- 289 of 316 organization ownership entries matched enrollment IDs in ingested events; these are repair candidates, not approved deletions.

## Scope
### In scope
- Event-aware course identification, validation before ownership writes and regression tests.
- Scoped safe diagnostic logs without payloads, tokens or personal data.
- Evidence-gated, auditable and reversible reconciliation tooling; no production execution.
- Export regression checks and operational documentation.
### Out of scope
- Frontend, PDF redesign, permissions expansion, Courses partition-key changes, broad 404 suppression and unrelated audit work.

## Capabilities
### New capabilities
- `course-ownership-integrity`: event-aware ownership registration and controlled repair of proven enrollment-key contamination.
### Modified capabilities
- None: no existing OpenSpec capability is present in this repository.

## Approach
Resolve identifiers according to the event contract rather than treating a topic partition key as a universal course ID. Preserve lifecycle key validation, organization isolation and idempotency. Choose the narrowest non-destructive reconciliation mechanism after reviewing all ownership readers and PostgreSQL constraints. Retain distinct entry-point authorization and the existing PDF pipeline.

## Risks and mitigation
- Wrong repair classification: require retained source evidence, same-organization checks and operator review; reject ambiguity.
- Continued contamination during repair: deploy consumer prevention first.
- Hidden report omissions: never treat arbitrary 404s as valid missing-course responses.
- Testing restriction: strict TDD is required, but builds are forbidden; record executable checks and any unresolved validation gate honestly.

## Dependencies and ownership
Coordinate changes to US-08/T2a consumer ownership (teammate in the sprint assignment); integration review is independent. This session explicitly requests this scoped fix, not unrelated tasks. GitHub issue links and validation evidence belong in the final PR.

## Rollback
Revert code independently of any operator repair. Repair must preserve original associations and provide guarded restoration. Never rewrite applied migrations or delete historical events/metrics.

## Success criteria
- Enrollment events never register their enrollment ID as a course.
- Valid cohort events retain expected behavior and cross-organization writes are rejected.
- Existing proven contamination can be reconciled with preview, audit and rollback.
- Report generation is checked against the incident fixture without changing Settings behavior.
