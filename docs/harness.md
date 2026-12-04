# Harness setup

This repo is host-neutral (no GitHub Actions). Harness can read it through a GitHub connector,
or it can be imported or mirrored into Harness Code.

## Build and deploy pipeline

`.harness/pipelines/retail.yaml` is a v1 (Harness 3.0) pipeline, `globalcorp-retail`, with two stages:

| Stage | Runs on | What it does |
|---|---|---|
| Build | Harness Cloud | Secret scan (Gitleaks) and code scan (Semgrep); Test Intelligence (`./gradlew test`) and PostgreSQL integration tests (Testcontainers); builds and pushes the image to registry `<project>-globalcorp`; scans it (Trivy, criticals with a fix fail the build); adds SLSA provenance, a keyless Cosign signature and an attested SBOM; packages `chart/retail` with that image written into `values.yaml` (`image.ref`) and pushes it to `<project>-globalcorp-charts` as version `1.0.<run number>` |
| Deploy | a pod in the delegate's namespace | Verifies the image signature and waits for a manual approval, then a rolling deploy of the org service `retail` to environment `Dev`, infrastructure `Globalcorp cluster`, namespace `<project>-retail`, and a smoke test from inside the cluster. Rolls back on failure |

`<project>` is the project identifier in lower case with `_` turned into `-`, so the attendee project
`jauntybadger` builds into `jauntybadger-globalcorp` and deploys into `jauntybadger-retail`. The pipeline
has no hard-coded org or project, so the same file works in every workshop project.

It relies on org-level pieces (cluster connector, chart connector, environment, infrastructure, service)
and on the project's two registries, which `globalcorp-platform/scripts/harness-bootstrap.sh` creates.
`globalcorp-platform/docs/harness.md` lists them all.

Other Harness files: `.ticonfig.yaml` (paths Test Intelligence ignores) and the `Dockerfile`.

Add Push and Pull Request webhook triggers. Test Intelligence needs the PR opened and PR merged events.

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
- The service's readiness probe fails until the changelog is applied, so the Deploy stage waits.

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

## Deploy

The chart the Deploy stage installs already names the exact image, so the stage takes no values from
the pipeline. Plain `helm install` still works: `image.ref` is empty by default and the chart falls back
to `image.repository:image.tag`.

The pipeline deploys in-memory storage. `storage.mode=db` needs PostgreSQL and the password secret
(`globalcorp-retail-db`, key `password`) in the `<project>-retail` namespace, which the pipeline doesn't
create yet.
