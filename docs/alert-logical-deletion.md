# Monitoring alert logical deletion

`DELETE /api/backoffice/reports/alerts/{id}` (also `/api/reports/alerts/{id}`) is ADMIN-only. Success returns **204 with no body**. Missing or already removed alerts return 404; invalid UUIDs return 400; anonymous callers return 401 and other roles return 403 through the existing security/error handlers.

The transaction applies the existing ADMIN report scope and atomically sets `reporting.alert.deleted_at`. It preserves status, measured value, timestamps, notification metadata and the linked threshold. It does not publish Kafka events, revoke notices, disable thresholds or touch manual alerts.

The entity SQL restriction excludes removed records from repository reads, paginated history, counts, overview projections and evaluator lookups. The notification claim explicitly requires a non-deleted row. Dynamic updates ensure an evaluator that loaded an alert before deletion cannot overwrite its deletion marker with the old null value when updating a metric.

V56 changes the partial unique index so only non-deleted ACTIVE alerts occupy a threshold/course slot. If the indicator is still outside its threshold, a later evaluation may create a new alert with a different ID. A removed RESOLVED record also stays stored and hidden. This is removal from operational lists, not manual resolution.

Deploy the migration/backend before the FE deletion action. Deploying the FE first yields a handled deletion error, not a successful local-only removal. Rolling back the application without the SQL restriction exposes stored removed rows again; the migration does not erase records.

Tracking: Taiga #14159 / HU23 #10374; [FE issue #1668](https://github.com/platform-org/platform-frontend/issues/1668). Máximo approved this behavior explicitly on 27/10/2026.

Verification lives in `AlertHistoryIntegrationTest` (real PostgreSQL, both prefixes, persisted row, list/page/count exclusion, replacement uniqueness, authorization and repeat/missing deletion) and `AlertDeletionServiceImplTest` (scope, input handling and atomic update). `FlywayMigrationsIntegrationTest` verifies V56 and its column/index metadata. Fixtures use isolated Testcontainers databases; no shared platform data is deleted. The command has its own thin controller and service, leaving the periodic evaluator unchanged.

Final local gate on 27/10/2026: `mvnw.cmd -o verify` completed with BUILD SUCCESS, 5,087 tests, zero failures/errors and five skipped tests. Checkstyle reported zero violations; PMD and all JaCoCo checks passed. Line coverage was 97.99% (7,305 covered / 150 missed). The focused gate also passed 103 tests with PostgreSQL and all analyzers. These results do not claim a deployed browser integration test or human peer review.
