# Course ownership integrity

## ADDED Requirements

### Requirement: Event-aware enrollment ownership
For `STUDENT_ENROLLED` and `STUDENT_UNENROLLED`, the consumer MUST resolve ownership from the canonical textual `payload.course_cohort_id`. It MUST validate a textual nonblank `payload.enrollment_id` against the Kafka record key and require distinct enrollment/cohort identities. It MUST NOT use the enrollment key as a course fallback. The producer's Kafka partition key MUST remain unchanged.

#### Scenario: Enrollment key differs from the cohort
- **Given** a trusted enrollment event with enrollment `E`, cohort `C`, organization `O`, and record key `E`, where `E != C`.
- **When** the consumer accepts the event.
- **Then** it MUST establish or validate ownership of `C` under `O`, MUST NOT register `E` as a course, and MUST preserve the normal event ingestion/projection path.

#### Scenario: Enrollment key contradicts payload
- **Given** an enrollment event whose record key does not match `payload.enrollment_id`.
- **When** the consumer validates event identity.
- **Then** it MUST reject the event through existing ingestion failure/DLT handling before ownership registration or idempotency reservation.

#### Scenario: Required enrollment identity is malformed
- **Given** an enrollment event with a missing, null, blank, numeric, array or object identity field, or a non-object payload.
- **When** the consumer resolves the course identity.
- **Then** it MUST reject the event before ownership writes and MUST NOT fall back to the Kafka key or an unrelated generic field.

#### Scenario: Enrollment and cohort identities are identical
- **Given** an enrollment event whose enrollment and cohort fields have the same value.
- **When** event identity is validated.
- **Then** it MUST be rejected before ownership registration rather than registering the enrollment key as a course.

#### Scenario: Unrelated generic fields are present
- **Given** an enrollment event with valid canonical enrollment and cohort fields and other generic ID fields.
- **When** ownership is resolved.
- **Then** the canonical cohort field MUST determine ownership; a permissive display resolver MUST NOT decide authorization.

### Requirement: Preserve ownership isolation and existing lifecycle behavior
The fix MUST preserve organization resolution, first trusted ownership, idempotency, feature flags, audit transaction boundaries and existing valid lifecycle/survey behavior. It MUST NOT impose new UUID restrictions on unrelated legacy paths. Unknown-event handling outside the enrollment correction MUST remain unchanged and MUST be documented as out of scope.

#### Scenario: Cohort has a different owner
- **Given** a valid enrollment event for organization `O` naming a cohort already owned by another organization.
- **When** ownership validation executes.
- **Then** the event MUST be rejected without overwriting the existing owner or registering its enrollment ID.

#### Scenario: Duplicate enrollment event
- **Given** an already processed valid enrollment event.
- **When** it is redelivered.
- **Then** existing idempotency behavior MUST prevent repeated business projection and ownership MUST remain associated with the cohort.

#### Scenario: Existing lifecycle and legacy survey events
- **Given** valid non-enrollment events supported before the correction, including legacy non-UUID course identifiers.
- **When** they are processed after the correction.
- **Then** their existing key checks, projection, flags and audit transaction behavior MUST remain intact.

#### Scenario: Catalog declaration
- **Given** a parameter catalog declaration on `courses.events`.
- **When** the consumer receives it.
- **Then** the existing early skip MUST remain and no ownership MUST be learned.

### Requirement: Non-destructive logical invalidation
The system MUST support logical invalidation of evidence-proven wrong course ownership associations without hard deleting ownership, events, metrics or historical snapshots. All normal ORM ownership readers MUST consistently exclude invalidated associations, including `findById`, `findAll`, `findAllById` and the organization course discovery JPQL query. A quarantined primary key MUST NOT be silently reactivated by the normal native insert path.

#### Scenario: Association is invalidated
- **Given** an association invalidated by an approved repair.
- **When** authorization, alert, refresh, name lookup or export discovery uses normal ORM ownership reads.
- **Then** the association MUST be treated as unavailable by every listed repository read path while its original database row remains retained.

#### Scenario: Attempt to register quarantined identifier
- **Given** an invalidated association still occupying its primary key.
- **When** ordinary registration attempts to insert that identifier.
- **Then** it MUST NOT overwrite, reactivate or reassign the row; the existing conflict-safe insertion and filtered validation MUST fail closed.

### Requirement: Evidence-gated operator reconciliation
Data reconciliation MUST be an explicit operator operation, not an automatic Flyway data backfill. A new migration MAY add only the supporting schema. The tooling MUST provide a read-only preview, approved candidate manifest, transactional apply, persistent repair journal and guarded rollback. No production repair is authorized by this change.

#### Scenario: Candidate preview
- **Given** stored enrollment event evidence and ownership associations.
- **When** the preview runs.
- **Then** it MUST identify candidate enrollment/cohort pairs and relevant original registration metadata without mutating data; ambiguity MUST remain visible rather than be auto-approved.

#### Scenario: Approved association is repaired
- **Given** an explicit reviewed candidate with source event, expected original registration time and organization, and authoritative Courses confirmation that the bad ID is not a cohort and the replacement cohort belongs to that organization.
- **When** apply validates and locks the candidate set.
- **Then** it MUST require a matching enrollment event and same-organization evidence, distinct valid enrollment/cohort identities, one unambiguous replacement, no conflicting replacement owner and no unreviewed legitimate-course collision/reference; it MUST ensure the correct association, journal the repair, and logically invalidate only the approved wrong row in one transaction.

#### Scenario: Candidate evidence changed or conflicts
- **Given** missing evidence, stale registration metadata, organization mismatch, ambiguous replacement, conflicting replacement ownership or failed authoritative confirmation.
- **When** apply validates the candidate set.
- **Then** the operation MUST abort without partial changes and MUST NOT reinterpret uncertainty as permission to invalidate a row.

#### Scenario: Repeated or concurrent apply
- **Given** the same approved repair is submitted more than once or concurrently.
- **When** the tooling executes.
- **Then** it MUST serialize conflicting work and produce no duplicate invalidation or journal application; incompatible reuse of a batch/candidate identity MUST fail safely.

#### Scenario: Guarded rollback
- **Given** an applied repair batch and unchanged expected invalidation state.
- **When** an operator requests rollback for that batch.
- **Then** the operation MUST restore only the affected original ownership visibility, retain the repair history with rollback evidence, and MUST NOT delete the correct cohort association, overwrite another owner or change historical events/metrics.

#### Scenario: Rollback state has diverged
- **Given** a repaired row or journal state changed since the selected batch.
- **When** rollback validates it.
- **Then** rollback MUST abort rather than overwrite subsequent work; repeated rollback of an already restored batch MUST be safe.

### Requirement: Preserve reporting and diagnostic boundaries
The fix MUST preserve Settings and Platform authorization, HTTP contracts, report generation and PDF presentation. It MUST NOT broadly suppress 404 responses, expand scopes, change Courses endpoints to course-base endpoints or log tokens, personal data or complete payloads. Diagnostic messages SHOULD identify event type, correlation/event identity, resolution source and outcome using existing logging conventions.

#### Scenario: Incident fixture after approved reconciliation
- **Given** the incident enrollment-key association is repaired and its real active cohort remains available.
- **When** Platform requests an organization report for an eligible period.
- **Then** discovery MUST use the real cohort instead of the enrollment identifier, without modifying the Settings selection contract or the shared PDF pipeline.

#### Scenario: A real dependency failure remains
- **Given** Courses returns an unrelated resource/routing failure, authorization failure or timeout.
- **When** report verification executes.
- **Then** the existing failure policy MUST remain; the correction MUST NOT silently produce a complete-looking report by skipping arbitrary failures.

### Requirement: Evidence-based verification gate
Tests MUST be authored before their implementation changes. Strict TDD status MUST remain explicit. Because compilation/builds are prohibited in this session, unexecuted Java tests MUST NOT be reported as passed, stale compiled classes MUST NOT be used as proof, and the PR MUST remain draft until required executable Java/integration verification is recorded. SQL fixtures MAY run in an isolated local PostgreSQL instance without building images or changing production.

#### Scenario: Java runtime verification cannot execute
- **Given** changed Java source and the no-build restriction.
- **When** implementation and verification artifacts are updated.
- **Then** they MUST distinguish tests authored/static review from executed RED/GREEN, leave the runtime gate open and refrain from archiving the change as verified.
