# globalcorp-retail

Retail service for the Globalcorp demo estate: the store catalog and customer orders.
The `globalcorp-heritage` UI calls it when `RETAIL_MODE=http`.

- **Stack:** Ruby 3.4, Rails 8.1 (API-only), Puma
- **Storage:** in-memory (default) or **PostgreSQL 17**, chosen with `STORAGE_MODE`
- **Schema and catalog:** a Liquibase changelog in [`db/changelog`](db/changelog), applied by
  Harness Database DevOps. Rails migrations are not used.
- **Tests:** RSpec with **rspec-rails 8.x**, inside Harness Test Intelligence's supported 7.x–8.x
  range (don't move past 8.x). Unit and request specs in `spec/` for TI; PostgreSQL specs in `integration_spec/`.
- **Image:** `ruby:3.4.13-slim`, non-root UID 10001, read-only root filesystem; uses ~90 MiB at runtime

## Quick start (Docker only; no local Ruby needed)

```bash
docker compose up --build                            # PostgreSQL + Liquibase + API on :8083
docker compose --profile test run --rm integration   # PostgreSQL integration specs
docker run --rm -v "$PWD:/app" -w /app ruby:3.4.13 sh -c "bundle install && bundle exec rspec"   # unit specs
```

Then try `curl localhost:8083/api/v1/users/jdoe/orders`.

## API

Implements the retail section of the shared
[API contract](https://github.com/suchcodewow/globalcorp-heritage/blob/main/docs/api-contracts.md):

| Method | Path |
|---|---|
| GET | `/api/v1/products` |
| GET | `/api/v1/users/{username}/orders` |
| GET | `/api/v1/users/{username}/orders/{id}` (404 problem+json if missing) |
| POST | `/api/v1/users/{username}/orders` |
| GET | `/health/live`, `/health/ready` |

An unknown username is created on first request, with 3–10 orders from the last year
generated from a seed derived from the username. Order status follows order age (processing,
shipped, then delivered or returned).

Invalid orders (empty cart, unknown SKU, quantity outside 1–99, malformed JSON) return **200** with
`success: false` and a friendly message, as the contract requires.

## Configuration

| Env var | Default | Purpose |
|---|---|---|
| `STORAGE_MODE` | `memory` | `memory` or `db` |
| `RETAIL_DB_CONNECTION` | | Full `postgres://` URL (overrides the parts below) |
| `PGHOST` / `PGPORT` | `localhost` / `5432` | read by libpq |
| `PGDATABASE` / `PGUSER` | `retail` / | |
| `PGPASSWORD` | | Use a Kubernetes secret (see `chart/retail/values.yaml`) |
| `RAILS_MAX_THREADS` | `3` | Puma threads and DB pool size |

In `db` mode `/health/ready` returns 503 until PostgreSQL is reachable **and** the changelog
is applied, and again if the schema is rolled back.

## Schema and catalog changes

The catalog is reference data seeded by the changelog (`002-seed-catalog.sql`), so a price change
or new product is a reviewed, reversible database change. Keep `Retail::Catalog::PRODUCTS` in
step with it; an integration spec checks that they match.

Order lines copy the product name and price at order time, and `order_items.sku` deliberately has
no foreign key to `products`. Discontinuing a product, or rolling back the catalog seed, never
blocks or rewrites order history.

1. Add a new file under `db/changelog/changes/` (Liquibase formatted SQL, with a `--rollback`).
2. Include it at the end of `db/changelog/changelog.yaml`.
3. Never edit a changeset that has already been applied.

## Layout

```
app/domain/retail/     value objects, seeds, catalog, generator, business rules
app/storage/retail/    memory and PostgreSQL repositories
app/controllers/       API, health
config/initializers/retail.rb   storage selection
db/changelog/          Liquibase changelog (schema + catalog seed)
spec/                  Test Intelligence suite (no database)
integration_spec/      PostgreSQL specs (resets a *_test database)
chart/retail/          Helm chart
.harness/              Harness pipeline YAML
```
