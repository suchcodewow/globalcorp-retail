# Harness setup

This repo is host-neutral (no GitHub Actions). Harness can read it through a GitHub connector,
or it can be imported or mirrored into Harness Code.

## CI

| File | Purpose |
|---|---|
| `.harness/pipelines/retail-ci.yaml` | Test Intelligence (`./gradlew test`), PostgreSQL integration tests (Testcontainers), then build and push |
| `.ticonfig.yaml` | Paths Test Intelligence ignores |
| `Dockerfile` | Self-contained multi-stage build |

1. The pipeline lives in Harness at org `globalcorp`, project `default` (account HarnessEvents). Code lives in the project's
   Harness Code repo `globalcorp-retail` (the codebase has no connector), images are pushed
   to the project's Artifact Registry `globalcorp-images`, and build images are pulled through
   `org.dockerhub` (anonymous).
2. Import the pipeline from the Harness Code repo (`.harness/pipelines/`). For another project, change
   the org and project at the top of the YAML.
3. Add Push and Pull Request webhook triggers. TI needs the PR opened and PR merged events.

Notes:
- The Test step runs `./gradlew test`, which covers `src/test` only and needs no database, so TI
  selection is clean. Tests are split by area (`SeedsTest`, `GeneratorTest`, `RetailServiceTest`,
  `MemoryRepositoryTest`, `StorageSettingsTest`, `ApiTest`).
- Gradle is pinned to 9.0.0 through the wrapper. Harness lists Gradle 7.x to 9.0.x for TI, so
  don't let dependency bots move the wrapper past 9.0.x.
- `build.gradle.kts` already has the two settings the older Run Tests step (TI v1) needs: it
  passes `HARNESS_JAVA_AGENT` to the test JVM and sets `isFailOnNoMatchingTests = false`. Both are
  no-ops for local builds and the newer Test step.
- JUnit XML lands in `build/test-results/test/` (Gradle's default).
- The integration step runs on the build VM itself (no container image) so Testcontainers can use
  its Docker daemon. On a Kubernetes build farm, add a Docker-in-Docker background step or drop it.
  If the VM has no JDK 21, Gradle downloads one (foojay toolchain resolver in `settings.gradle.kts`).

## Database DevOps (PostgreSQL)

The schema is owned by Liquibase, not the application:

- Changelog: `db/changelog/changelog.yaml` (includes `changes/*.sql`)
- Every changeset has a `--rollback`, so Harness can roll back schema changes.
- The service's readiness probe fails until the changelog is applied, so CD waits.

Setup:
1. Database schema: point it at this repo and `db/changelog/changelog.yaml`.
2. Database instance: a JDBC connector with URL `jdbc:postgresql://<host>:5432/retail` and the
   `retail` user. Inside the cluster that's `jdbc:postgresql://globalcorp-postgres:5432/retail`.
3. In the deploy pipeline, apply the schema before rolling out the retail service. The
   changelog also seeds the product catalog, so catalog changes ship as database changes.

The `003-profile-and-shipping.sql` changeset adds the `customer_profiles` table and the
`orders.ship_to` column, each with a rollback. Customers created before it ran get a profile
the first time their profile is read, so the changeset can be applied while the service is up.

Readiness also flips back to 503 if the schema is rolled back while the service runs, which lets you demo
Harness's rollback and Kubernetes traffic management together.

## CD

Use `chart/retail` as a Helm service. Override `image.repository` and `image.tag` from the
artifact, and set `storage.mode=db` with the PostgreSQL password in a secret
(`globalcorp-retail-db`, key `password`) to run against PostgreSQL.
