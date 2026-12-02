# globalcorp-retail

Retail service for the Globalcorp demo estate: the store catalog, customer orders, and each customer's shipping address and card on file.
The `globalcorp-heritage` UI calls it when `RETAIL_MODE=http`.

- Stack: Kotlin 2.3 on JDK 21, Ktor 3.6 (Netty), plain JDBC with HikariCP
- Build: Gradle 9.0.0 wrapper with Kotlin DSL and a version catalog (`gradle/libs.versions.toml`)
- Storage: in-memory (default) or PostgreSQL 17, chosen with `STORAGE_MODE`
- Schema and catalog: a Liquibase changelog in [`db/changelog`](db/changelog), applied by
  Harness Database DevOps. The service never creates tables.
- Tests: JUnit 5. `src/test` (no database) for Harness Test Intelligence;
  `src/integrationTest` runs against PostgreSQL with Testcontainers.
- Image: `eclipse-temurin:21-jre-alpine`, non-root UID 10001, read-only root filesystem; uses ~115 MiB at runtime

> Harness Test Intelligence supports Gradle 7.x to 9.0.x. Keep the wrapper on 9.0.x.

## Quick start

Needs JDK 21 (Gradle downloads one if missing) and Docker.

```bash
./gradlew test                 # unit and API tests (the Test Intelligence suite)
./gradlew integrationTest      # PostgreSQL tests; Testcontainers starts postgres:17-alpine
docker compose up --build      # PostgreSQL + Liquibase + API on :8083
./gradlew run                  # API on :8080 with in-memory storage
```

Then try `curl localhost:8083/api/v1/users/jdoe/orders`.

## API

Implements the retail section of the shared
[API contract](https://github.com/suchcodewow/globalcorp-heritage/blob/main/docs/api-contracts.md):

| Method | Path |
|---|---|
| GET | `/api/v1/products` |
| GET | `/api/v1/users/{username}/profile` |
| GET | `/api/v1/users/{username}/orders` |
| GET | `/api/v1/users/{username}/orders/{id}` (404 problem+json if missing) |
| POST | `/api/v1/users/{username}/orders` |
| GET | `/health/live`, `/health/ready` |

An unknown username is created on first request, with 3 to 10 orders from the last year
generated from a seed derived from the username. Order status follows order age (processing,
shipped, then delivered or returned).

The profile holds a generated shipping address and a fake card (brand, last four digits, expiry
and holder name). The service never creates or stores a full card number. Orders record the
address they shipped to. A new order ships to the profile address unless the request includes a
`shippingAddress`, which must have a full name, first address line, city, state, postal code
(3 to 10 characters) and country, each at most 100 characters. Generated order history ships to
the profile address. Orders placed before the `003` changeset have a null `shippingAddress`.

Invalid orders (empty cart, unknown SKU, quantity outside 1 to 99, incomplete shipping address, malformed JSON) return 200 with
`success: false` and a friendly message, as the contract requires.

## Configuration

| Env var | Default | Purpose |
|---|---|---|
| `STORAGE_MODE` | `memory` | `memory` or `db` |
| `RETAIL_DB_CONNECTION` | | A `postgres://` or `jdbc:postgresql://` URL (overrides the parts below) |
| `PGHOST` / `PGPORT` | `localhost` / `5432` | |
| `PGDATABASE` / `PGUSER` | `retail` / | |
| `PGPASSWORD` | | Use a Kubernetes secret (see `chart/retail/values.yaml`) |
| `RETAIL_DB_POOL_SIZE` | `5` | Connection pool size |
| `PORT` | `8080` | HTTP port |
| `LOG_LEVEL` | `INFO` | |

In `db` mode the service starts even if PostgreSQL is down. `/health/ready` returns 503 until
PostgreSQL is reachable and the changelog is applied, and again if the schema is rolled back.

## Schema and catalog changes

The catalog is reference data seeded by the changelog (`002-seed-catalog.sql`), so a price change
or new product is a reviewed, reversible database change. Keep `Catalog.products` in step with it;
an integration test checks that they match.

Order lines copy the product name and price at order time, and `order_items.sku` deliberately has
no foreign key to `products`. Discontinuing a product, or rolling back the catalog seed, never
blocks or rewrites order history.

1. Add a new file under `db/changelog/changes/` (Liquibase formatted SQL, with a `--rollback`).
2. Include it at the end of `db/changelog/changelog.yaml`.
3. Never edit a changeset that has already been applied.

## Layout

```
src/main/kotlin/com/globalcorp/retail/
  domain/      models, seeds, catalog, generator, business rules
  storage/     memory and PostgreSQL repositories, storage settings
  api/         Ktor routes
src/test/            Test Intelligence suite (no database)
src/integrationTest/ PostgreSQL tests (Testcontainers)
db/changelog/        Liquibase changelog (schema + catalog seed)
chart/retail/        Helm chart
.harness/            Harness pipeline YAML
```
