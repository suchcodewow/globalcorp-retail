# Harness setup

This repo is host-neutral (no GitHub Actions). Harness can read it through a GitHub connector,
or it can be imported or mirrored into Harness Code.

## CI

| File | Purpose |
|---|---|
| `.harness/pipelines/retail-ci.yaml` | Test Intelligence (spec/), PostgreSQL integration specs against a background PostgreSQL, then build and push |
| `.ticonfig.yaml` | Paths Test Intelligence ignores |
| `Dockerfile` | Self-contained multi-stage build |

1. Create a Git connector for `suchcodewow/globalcorp-retail` (or use Harness Code).
2. Create a Docker Registry connector for `ghcr.io` with `write:packages`.
3. Replace the `REPLACE_ME_*` values and import the pipeline from Git.
4. Add Push and Pull Request webhook triggers. TI needs the PR opened and PR merged events.

Notes:
- The Test step runs `spec/` only, with no database, so TI selection is clean. TI's default Ruby
  glob is `**/spec/**/*_spec.rb`; PostgreSQL specs are in `integration_spec/` so TI never selects
  them. Specs are split by area (`domain/seeds`, `domain/generator`, `domain/service`,
  `storage/memory_repository`, `requests/api`).
- **rspec-rails is pinned to 8.x.** Harness lists RSpec support as 7.x–8.x, which matches
  rspec-rails versions, which is why this service is Rails rather than Sinatra.
- JUnit XML comes from `rspec_junit_formatter` and lands in `results/`.
- The integration step uses a Harness **Background** step running `postgres:17-alpine`. The specs
  refuse to run unless the database name ends in `_test`, because they reset its schema.

## Database DevOps (PostgreSQL)

The schema is owned by Liquibase, not the application:

- Changelog: `db/changelog/changelog.yaml` (includes `changes/*.sql`)
- Every changeset has a `--rollback`, so Harness can roll back schema changes.
- The service's readiness probe fails until the changelog is applied, so CD naturally waits.

Setup:
1. **Database schema:** point it at this repo and `db/changelog/changelog.yaml`.
2. **Database instance:** a JDBC connector with URL `jdbc:postgresql://<host>:5432/retail` and the
   `retail` user. Inside the cluster that's `jdbc:postgresql://globalcorp-postgres:5432/retail`.
3. In the deploy pipeline, apply the schema **before** rolling out the retail service. The
   changelog also seeds the product catalog, so catalog changes ship as database changes.

Readiness also flips back to 503 if the schema is rolled back while the service runs, which shows
Harness's rollback and Kubernetes traffic management working together.

## CD

Use `chart/retail` as a Helm service. Override `image.repository` and `image.tag` from the
artifact, and set `storage.mode=db` with the PostgreSQL password in a secret
(`globalcorp-retail-db`, key `password`) to run against PostgreSQL.
