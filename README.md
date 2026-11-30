# Ask Your Data: plain-English questions on Oracle Database

A Java REST service. You send it a question in plain English, for example *"What are the 3 most
expensive products?"*. It then:

1. asks a text-to-SQL model to write the SQL,
2. rewrites the SQL for Oracle and safety-checks it,
3. runs it on Oracle Database Free as a read-only user,
4. returns the rows as JSON.

Every request, successful or not, is logged in Oracle by a PL/SQL package.

The model is my fine-tuned [English2SQL](https://github.com/Vignesh-Nayak123/EnglishToSql)
(Qwen2.5-Coder-1.5B + LoRA, trained on Spider). As an option, a general LLM can be used instead,
through my [Ollama gateway](https://github.com/Vignesh-Nayak123/ollama-gateway). There is also a stub
generator with fixed answers, so the service runs and can be tested without any model.

## Architecture

```
            POST /api/v1/ask {"question": "..."}
                         │
                ┌────────▼────────┐
                │  AskController  │  validation, JSON errors (GlobalExceptionHandler)
                └────────┬────────┘
                ┌────────▼────────┐
                │   AskService    │  runs the steps below, audits the outcome
                └────────┬────────┘
   ┌──────────────┬──────┴───────┬────────────────────┬──────────────────┐
   ▼              ▼              ▼                    ▼                  ▼
SchemaProvider  SqlGenerator   OracleDialectAdapter  SqlValidator     QueryRepository
data dictionary (interface)    SQLite -> Oracle      SELECT only,     runs SQL as
-> Spider DDL    │             rewrites              allow-listed     ASKDATA_RO
(cached)         ├─ English2SqlGenerator ── HTTP ──► English2SQL server  /api/generate
                 ├─ GatewaySqlGenerator ─── HTTP ──► Ollama gateway  /v1/chat/completions
                 └─ StubSqlGenerator (fixed answers)
                                                       AuditRepository ── ASKDATA (owner)
                                                       └─ QUERY_AUDIT_PKG.LOG_REQUEST / GET_STATS
```

Layers: `api` (controller, DTOs, exception handler) → `service` → `repository`, `schema`,
`generator` and `sql`. The interface `SqlGenerator` has three implementations.
`GeneratorConfig` picks one from the `askdata.generator` setting.

### Two database users

| User | Owns / may do | Used for |
|------|---------------|----------|
| `ASKDATA` | owns `customers`, `products`, `orders`, `order_items`, `QUERY_AUDIT`, `QUERY_AUDIT_PKG` | data dictionary, audit log, history, stats |
| `ASKDATA_RO` | `SELECT` on the four business tables only | running model-generated SQL |

The Java validator is the first defence. The read-only user is the second. Even if a bad query
passed the validator, Oracle would refuse to let it write. The smoke test checks this: a `DELETE`
as `ASKDATA_RO` fails with `ORA-41900`.

### PL/SQL package `QUERY_AUDIT_PKG` ([db/init/03_audit_package.sql](db/init/03_audit_package.sql))

- `LOG_REQUEST(question, generated_sql, executed_sql, status, row_count, latency_ms, error_message, OUT audit_id)`
  inserts into `QUERY_AUDIT` and commits.
- `GET_STATS(OUT total, OUT success, OUT rejected, OUT failed, OUT success_rate, OUT avg_latency_ms)`
  computes the numbers behind `/api/v1/stats`.

Java calls both with Spring's `SimpleJdbcCall` ([AuditRepository](src/main/java/com/askdata/repository/AuditRepository.java)).

## Run it

Prerequisite: Docker (with Compose). Java and Maven are not needed to run it. Both are
only needed for the tests, and the Maven wrapper `./mvnw` downloads Maven itself.

**Without a model (stub generator):**

```bash
ASKDATA_GENERATOR=stub docker compose up -d --build
```

On Windows PowerShell: `$env:ASKDATA_GENERATOR="stub"; docker compose up -d --build`

**With the fine-tuned model:** start the English2SQL server on the host first. It needs the model
weights and a GPU; see that repo.

```bash
# in the EnglishToSql repo
uvicorn app.server:app --port 8000
# in this repo (english2sql is the default generator)
docker compose up -d --build
```

**With the Ollama gateway instead:** `ASKDATA_GENERATOR=gateway docker compose up -d --build`. Set
`GATEWAY_URL`, `GATEWAY_MODEL` (default `llama3.2:3b`) and `GATEWAY_API_KEY` if needed.

The first start takes a few minutes, because the Oracle image is downloaded and the init scripts in
[db/init](db/init) create the users, tables, seed data, audit package and grants. If the app starts
before those scripts finish, it exits and Docker restarts it (`restart: on-failure`).

| URL | What |
|-----|------|
| http://localhost:8080/swagger-ui.html | Swagger UI |
| http://localhost:8080/actuator/health | health, including both Oracle connection pools |
| `localhost:1522/FREEPDB1` | Oracle, from the host (1522, so it does not clash with a local Oracle on 1521) |

## curl examples

The questions below are the ones the stub knows, so they work in every mode. With the real model,
ask anything about customers, products, orders and order items.

```bash
curl -s -X POST localhost:8080/api/v1/ask -H "Content-Type: application/json" \
     -d '{"question": "What are the 3 most expensive products?"}'
```

```json
{"question":"What are the 3 most expensive products?","generator":"stub",
 "generatedSql":"SELECT name, price FROM products ORDER BY price DESC LIMIT 3",
 "executedSql":"SELECT name, price FROM products ORDER BY price DESC FETCH FIRST 3 ROWS ONLY",
 "columns":["name","price"],
 "rows":[{"name":"Laptop Pro 14","price":1299},{"name":"Standing Desk","price":450},{"name":"Monitor 27 inch","price":329}],
 "rowCount":3,"latencyMs":5,"status":"SUCCESS","auditId":8}
```

`generatedSql` is what the model wrote, in SQLite style. `executedSql` is what actually ran on Oracle.

```bash
curl -s -X POST localhost:8080/api/v1/ask -H "Content-Type: application/json" \
     -d '{"question": "Which customers are from India?"}'
curl -s -X POST localhost:8080/api/v1/ask -H "Content-Type: application/json" \
     -d '{"question": "How many orders has each customer placed?"}'
curl -s -X POST localhost:8080/api/v1/ask -H "Content-Type: application/json" \
     -d '{"question": "What is the total revenue per product category?"}'

# The safety check in action: the stub "generates" a DELETE, which is rejected and never run
curl -s -X POST localhost:8080/api/v1/ask -H "Content-Type: application/json" \
     -d '{"question": "delete all customers"}'
# {"status":422,"error":"SQL_REJECTED","message":"Only SELECT queries are allowed","sql":"DELETE FROM customers",...}

curl -s localhost:8080/api/v1/history   # recent requests, read from QUERY_AUDIT
curl -s localhost:8080/api/v1/stats     # {"total":10,"success":6,"rejected":2,"failed":2,"successRate":60.0,"avgLatencyMs":1870}
```

## API

| Method | Path | Returns |
|--------|------|---------|
| POST | `/api/v1/ask` | generated SQL, executed SQL, columns, rows, latency, status, audit id |
| GET | `/api/v1/history` | latest 20 audited requests, newest first |
| GET | `/api/v1/stats` | totals and success rate from `QUERY_AUDIT_PKG.GET_STATS` |
| GET | `/actuator/health` | service and database health |

Errors always use the same JSON shape: `timestamp, status, error, message, sql (when relevant), path`.

| HTTP | `error` | When | Audit status |
|------|---------|------|--------------|
| 400 | `INVALID_REQUEST` | blank or missing question, bad JSON | not audited |
| 422 | `SQL_REJECTED` | generated SQL failed the safety checks | `REJECTED` |
| 422 | `SQL_EXECUTION_FAILED` | Oracle error or 10 s query timeout | `EXECUTION_FAILED` |
| 502 | `GENERATION_FAILED` | model answered but gave no usable SQL | `GENERATION_FAILED` |
| 503 | `MODEL_UNAVAILABLE` | model server down, unreachable or still loading | `GENERATION_FAILED` |

## What the model sees: SchemaProvider

The model was trained on Spider, whose schemas are SQLite DDL. [`SchemaProvider`](src/main/java/com/askdata/schema/SchemaProvider.java)
reads `USER_TAB_COLUMNS`, `USER_CONSTRAINTS` and `USER_CONS_COLUMNS` for the allow-listed tables.
It renders them in that same format and caches the result:

```
CREATE TABLE "orders" (
"order_id" INTEGER,
"customer_id" INTEGER,
"order_date" DATETIME,
"status" TEXT,
PRIMARY KEY ("order_id"),
FOREIGN KEY ("customer_id") REFERENCES "customers"("customer_id")
);
```

Type mapping: `NUMBER` with no decimals → `INTEGER`, `NUMBER` with decimals → `REAL`,
`DATE`/`TIMESTAMP` → `DATETIME`, everything else → `TEXT`.

## Oracle dialect adapter: what it covers

[`OracleDialectAdapter`](src/main/java/com/askdata/sql/OracleDialectAdapter.java) rewrites SQLite-isms.
Text inside string literals is never changed.

| SQLite (model output) | Oracle |
|---|---|
| trailing `;` | removed |
| `LIMIT n` | `FETCH FIRST n ROWS ONLY` |
| `LIMIT n OFFSET m`, `LIMIT m, n` | `OFFSET m ROWS FETCH NEXT n ROWS ONLY` |
| `FROM customers AS T1 JOIN orders AS T2` | `FROM customers T1 JOIN orders T2` (Oracle forbids `AS` before a table alias) |
| `WHERE country = "India"` | `WHERE country = 'India'` (a double-quoted word that is not a known table/column becomes a string) |
| `"name"` where `name` is a known column | `name` |
| `IFNULL(` | `NVL(` |

**Not covered:** SQLite date functions (`strftime`, `date('now')`), `LIKE` case sensitivity (Oracle is
case-sensitive, SQLite is not for ASCII), SQLite's loose `GROUP BY`, `CAST(x AS TEXT)`. Queries that
use these fail in Oracle, return 422 and are audited as `EXECUTION_FAILED`.

## SQL validator: the rules

[`SqlValidator`](src/main/java/com/askdata/sql/SqlValidator.java) checks the SQL *after* the dialect
rewrite. It allows exactly one statement (one trailing `;` is tolerated). The SQL must start with
`SELECT` or `WITH`. It rejects comments, unterminated literals, DDL/DML/PL/SQL keywords (`INSERT`,
`UPDATE`, `DELETE`, `MERGE`, `INTO`, `DROP`, `GRANT`, `BEGIN`, ...) and `DBMS_*` / `UTL_*` calls.
Every table after `FROM`/`JOIN` must be on the allow-list (`askdata.allowed-tables`) or be a `WITH`
name, and schema-qualified names are rejected. Results are capped at 100 rows and queries time out
after 10 s.

## Tests

```bash
./mvnw test          # Windows: mvnw.cmd test
```

There are 57 unit tests, and none of them needs a database or a model:

- `SqlValidatorTest`: 13 queries that must pass and 15 rejection cases
- `OracleDialectAdapterTest`: each rewrite, plus "literals are never touched"
- `AskServiceTest`: the whole `/ask` flow with the stub generator, the real adapter and validator, and
  mocked repositories, with the audit status for each outcome
- `HttpGeneratorsTest`: the exact JSON sent to and read from the English2SQL and gateway APIs
  (`MockRestServiceServer`)
- `GeneratorHttpClientTest`: the real HTTP client against a real local server, checking it sends
  plain HTTP/1.1 with the JSON body (uvicorn drops the body of HTTP/2 upgrade requests)
- `SchemaProviderTest`: the DDL rendering and type mapping
- `AskControllerTest`: HTTP status codes and error JSON (`@WebMvcTest`)

GitHub Actions runs `./mvnw test` on every push and PR ([.github/workflows/ci.yml](.github/workflows/ci.yml)).

**End-to-end smoke test** against the real compose stack, with real Oracle, real PL/SQL and real grants:

```bash
ASKDATA_GENERATOR=stub docker compose up -d --build
./scripts/smoke-test.sh      # Git Bash on Windows
```

It runs 12 checks: health of both pools, five questions through the full flow (including the
`LIMIT`, `AS` alias and double-quote rewrites), rejection, generation failure, validation error,
history, stats, and the read-only user being unable to `DELETE`.

## Honest limitations

- **The real model was checked by hand, not in CI.** I ran three questions end to end through the
  fine-tuned English2SQL model (RTX 3050 6 GB laptop GPU), and all three returned correct rows on
  Oracle, taking 8–28 s each. The automated smoke test uses the stub, because CI has no GPU or model
  weights. The model's SQL can be looser than you might want: for example, it returned customer IDs
  rather than names for "How many orders has each customer placed?".
- **No accuracy numbers on Oracle.** The model's accuracy was measured on Spider/SQLite. How often its
  SQL is right for *this* schema on Oracle has not been measured.
- **The validator is a token scanner, not a SQL parser.** It is strict, and it can reject valid
  queries (for example a column named like a forbidden keyword). The read-only database user is
  what makes the design safe, not the validator alone.
- **The dialect adapter is small.** See "Not covered" above.
- **The schema cache does not refresh.** Restart the app after changing tables.
- **Dev-only passwords** are in `db/init/01_users.sql` and `application.yml`. Change them for any
  real deployment.
- Both model servers default to port 8000, so run one at a time or point `ENGLISH2SQL_URL` /
  `GATEWAY_URL` elsewhere.

## Project layout

```
src/main/java/com/askdata/
  api/          AskController, GlobalExceptionHandler, dto/ (request, response, error records)
  service/      AskService (the flow), QueryStatus
  generator/    SqlGenerator + English2Sql / Gateway / Stub implementations, PromptTemplates
  sql/          SqlValidator, OracleDialectAdapter
  schema/       SchemaProvider (data dictionary -> Spider DDL)
  repository/   QueryRepository (read-only user), AuditRepository (PL/SQL calls)
  config/       AskDataProperties, DataSourceConfig (two pools), GeneratorConfig
  exception/    AskDataException and its four subclasses
db/init/        01 users, 02 schema + seed data, 03 audit table + PL/SQL package, 04 grants
scripts/        smoke-test.sh
```
