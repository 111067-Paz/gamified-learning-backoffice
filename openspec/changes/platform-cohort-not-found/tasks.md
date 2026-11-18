# Tasks: Platform cohort-resource 404 classification

Issue: #426. Store: OpenSpec. Mode: automatic. One backend draft PR to `develop`.

## Review Workload Forecast

| Field | Value |
|---|---|
| Estimated changed lines | 100-250 code/tests plus compact SDD artifacts |
| 400-line budget risk | Medium when documentation is included |
| Chained PRs recommended | No |
| Delivery strategy | exception-ok; prior single-backend-PR size exception remains recorded |
| Chain strategy | size-exception |
| Decision needed before apply | No |

Decision needed before apply: No
Chained PRs recommended: No
Chain strategy: size-exception
400-line budget risk: Medium

## Phase 1: Contract
- [x] 1.1 Correct `proposal.md` to reflect current merged baseline and already-removed Python runner.
- [x] 1.2 Specify full standard ProblemDetail matching, dedicated-code compatibility, negative guards and caller semantics.
- [x] 1.3 Record design alternatives, operational limits, rollback and no-build verification gate.

## Phase 2: Test-first classifier correction
- [x] 2.1 Write focused tests first for complete observed standard signature and dedicated-code compatibility.
- [x] 2.2 Write negatives first: generic routing 404, wrong/missing/incorrectly typed code/detail/type/status/instance, embedded status string `"404"`, floating-point `404.0` and integral overflow, different requested ID/path, extra path/query/fragment, malformed and non-object JSON, non-404 transport status.
- [x] 2.3 Write discovery-versus-explicit-selection regressions: omit recognized absent discovery resource, preserve valid resources, reject explicit absent selection through existing mismatch, fail on unrecognized dependency error.
- [x] 2.4 Add conservative standard-response recognition using exact request resource identity; preserve dedicated branch, token invalidation and existing error policy.
- [x] 2.5 Add scoped recognizable-absence/omission diagnostics without payloads, tokens or personal data; no global TRACE.

## Phase 3: Independent verification
- [x] 3.1 Independently inspect requirements coverage, request-path construction and negative-case safety.
- [x] 3.2 Run permitted non-build static checks and record exact results; confirm no Python reintroduced and existing Java reconciliation suite preserved.
- [ ] 3.3 Execute source-valid focused Java tests and record RED/GREEN/runtime evidence when explicitly permitted. **BLOCKED under current no-build rule; no false pass.**
- [x] 3.4 Record unresolved data reconciliation and sequential discovery latency separately; do not claim complete report restoration.
- [x] 3.5 Produce verification report and apply evidence; keep runtime gates open and do not archive as verified.

## Phase 4: Delivery
- [x] 4.1 Commit the focused fix/tests/artifacts with Spanish Conventional Commits, no AI attribution.
- [x] 4.2 Open one backend **draft** PR to `develop`, linking `Closes #426` and explicit unexecuted verification/operational limits.
- [x] 4.3 Report PR URL and pending gates. No production repair, quarantine, cohort activation or frontend/PDF/permissions changes.

## Known current facts versus historical evidence
- Current merged Java reconciliation tests replace the historical Python runner; neither was executed for this patch.
- V181 is already deployed. Journal/invalidation counts observed by the parent remain zero; no repair is authorized here.
- The observed 431ms backend 503 is attributable to the structured 404 classifier mismatch; a future latency failure remains a separate risk, not the measured cause of that request.

## Delivery
- Draft backend PR: https://github.com/111067-Paz/gamified-learning-backoffice/pull/427, targeting develop and closing #426 on merge.
- Implementation commit: 21202a69f5. One PR; type:bug and size:exception.
- Task3.3 remains blocked. Production data repair and full report recovery are not claimed.
