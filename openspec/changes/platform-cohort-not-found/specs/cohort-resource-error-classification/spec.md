# Cohort resource error classification

## ADDED Requirements

### Requirement: Preserve the dedicated cohort-not-found contract
The verifier MUST preserve its existing handling of HTTP 404 responses whose textual `code` is `COURSE_COHORT_NOT_FOUND`. The new standard-response classifier MUST NOT broaden handling of other dedicated or generic error codes.

#### Scenario: Existing dedicated error remains supported
- **Given** Courses returns HTTP 404 with the existing dedicated `COURSE_COHORT_NOT_FOUND` code.
- **When** the verifier classifies the failure.
- **Then** it MUST continue to represent the cohort as absent using the existing optional result behavior.

### Requirement: Recognize the observed standard cohort-resource response conservatively
The verifier MAY recognize a standard HTTP 404 response as an absent cohort ONLY when its JSON object contains all of the following matching fields: textual `code` equal to `NOT_FOUND`, textual `detail` equal to `Course Cohort not found`, textual `type` equal to `https://tpi.utn.frc/errors/resource-not-found`, an integral JSON `status` representable as a Java `int` and exactly equal to 404, and textual `instance` equal to the exact cohort resource path for the requested identifier. The expected path MUST be derived from the configured request identity, not trusted from the response. Missing, mistyped or contradictory fields MUST NOT qualify. The transport status MUST also be HTTP 404. String `"404"`, floating-point `404.0`, and integral values outside the Java `int` range MUST NOT qualify, even if a coercion or truncation would produce 404.

#### Scenario: Observed response matches the requested cohort
- **Given** an HTTP 404 JSON ProblemDetail with the complete observed signature and `instance` equal to the exact resource path requested for cohort `C`.
- **When** the verifier evaluates it.
- **Then** it MUST represent the cohort as absent rather than converting that recognized response into service unavailability.

#### Scenario: Response names another cohort or resource
- **Given** the response otherwise matches but its `instance` contains a different identifier, a different resource path, only a matching suffix or extra query/fragment data.
- **When** the verifier classifies it.
- **Then** it MUST retain the existing service-unavailable failure behavior.

#### Scenario: Problem signature is incomplete or contradictory
- **Given** a missing or incorrect code, detail, type, embedded status or instance, including incorrect JSON value types.
- **When** classification executes.
- **Then** it MUST fail closed to the existing service-unavailable behavior and MUST NOT omit the resource as recognized absent data.

#### Scenario: Non-404 response copies the signature
- **Given** a response with the expected JSON signature but a transport status other than 404.
- **When** the verifier handles the failure.
- **Then** the response MUST NOT qualify as an absent cohort.

#### Scenario: Embedded status requires coercion or overflows
- **Given** the embedded status is string `"404"`, floating-point `404.0`, or an integral JSON value outside the Java `int` range.
- **When** the verifier classifies the response.
- **Then** it MUST reject the standard signature without string coercion, floating-point conversion or integer truncation, retaining existing service-unavailable behavior.

### Requirement: Preserve conservative treatment of routing and dependency failures
Generic Gateway/routing 404 responses, unrecognized codes/messages, malformed JSON, non-object JSON and ordinary dependency/authentication failures MUST remain failures under existing policy. The change MUST NOT skip every HTTP 404, expand permissions, change producer identities or keys, or replace cohort endpoints with course-base endpoints. Existing unauthorized-token invalidation MUST remain intact.

#### Scenario: Generic Gateway 404
- **Given** a Gateway or missing-route 404 lacking the full observed cohort-resource signature.
- **When** verification is attempted.
- **Then** the existing `ExternalServiceUnavailableException`/503 behavior MUST remain.

#### Scenario: Malformed or non-object error body
- **Given** invalid JSON, an array, scalar or null response body.
- **When** error classification reads it.
- **Then** it MUST not qualify as a known absent resource or leak an unintended parsing failure; the existing service-unavailable outcome MUST remain.

#### Scenario: Dependency authorization or availability failure
- **Given** HTTP 401/403, a server error, timeout, missing service token or other existing dependency failure.
- **When** the verifier executes.
- **Then** its current failure and token-handling semantics MUST be preserved.

### Requirement: Preserve discovery versus explicit-selection semantics
Recognized absent resources MUST retain the distinction already implemented by the verifier: organization discovery MAY omit them through an empty lookup result, while an explicitly selected unavailable course MUST be rejected through the existing organization mismatch behavior. Valid resources MUST continue to be verified and mapped normally.

#### Scenario: Discovery contains absent and available resources
- **Given** discovery candidates include a recognized absent cohort and a valid cohort in the requested organization.
- **When** `readOrganizationCourses` executes.
- **Then** it MUST omit only the recognized absent resource and retain the valid mapped cohort; an unrecognized failure anywhere MUST still fail the request.

#### Scenario: Client explicitly selects an unavailable resource
- **Given** an explicit client selection includes a cohort whose lookup returns a recognized absent-resource response.
- **When** `requireAllInOrganization` executes.
- **Then** it MUST reject the selection through the existing `ORGANIZATION_MISMATCH` behavior rather than silently remove it or return service unavailability solely for the recognized absence.

### Requirement: Make recognized absence observable without sensitive logging
Recognition and discovery omission MUST be observable through scoped warning/debug/trace diagnostics that distinguish them from dependency failure. Logs MUST NOT contain tokens, authorization headers, personal data or full response payloads. The change MUST NOT enable global TRACE logging.

#### Scenario: Recognized absent resource is omitted during discovery
- **Given** a fully recognized absent resource.
- **When** discovery omits it.
- **Then** existing request correlation SHOULD permit tracing the classified/omitted outcome without dumping sensitive data.

### Requirement: Preserve current delivery scope and verification honesty
The patch MUST preserve report/PDF/frontend behavior outside error classification, existing authorization and the Java reconciliation test suite. It MUST NOT perform data repair, cohort activation or automatic invalidation. The implementation MUST state that 290 pending contaminated mappings and sequential discovery latency remain separate operational concerns; this patch alone MUST NOT be represented as guaranteed complete report recovery.

#### Scenario: Patch is delivered without production repair
- **Given** the classifier patch is implemented but existing ownership associations have not been reconciled.
- **When** status is communicated.
- **Then** unresolved data repair and post-repair latency validation MUST remain explicit, with no assertion that all reports are restored.

#### Scenario: Java execution remains prohibited
- **Given** tests are authored first but compilation/builds are forbidden.
- **When** SDD verification and PR state are updated.
- **Then** Java RED/GREEN/runtime/coverage gates MUST remain unverified and the PR MUST remain draft; historical Python checks or stale target classes MUST NOT be presented as proof for this patch.
