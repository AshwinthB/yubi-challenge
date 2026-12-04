# Yubi Bond Engine

Java 21 bond pricing engine with a Spring Boot command-line batch mode and REST server mode.
Financial calculations remain in plain Java core packages; Spring is limited to application
startup, configuration, and the API.

## Docker quick start

From the project root in a Bash-compatible shell, build the image and run batch mode:

```shell
docker build -t bond-engine . && docker run --rm -v "$(pwd)/output:/app/output" bond-engine
```

Generated result files appear in `./output`. The Docker build runs the full Maven test suite and
fails if any test fails. To start server mode instead:

```shell
docker run --rm -p 8080:8080 bond-engine --bond-engine.mode=server
```

## Run locally

Build the executable jar:

```shell
mvn -B clean package
```

### Batch mode

Batch mode is the default. From the project root:

```shell
java -jar target/bond-engine.jar
```

It reads the configured bond, market and demand CSV files, then writes
`pricing_results.csv`, `elasticity_results.csv` and `run_summary.json` under `output\`.
Record-level pricing failures are written as `FAILED` rows and do not change the process exit
code. Missing or unreadable files and invalid configuration are fatal.

Paths and kernel can be overridden:

```shell
java -jar target/bond-engine.jar --bond-engine.input.bonds=data/sample_bonds.csv --bond-engine.input.market=data/market_data.csv --bond-engine.input.demand=data/demand_observations.csv --bond-engine.output.dir=output --bond-engine.kernel=OPTIMIZED
```

The batch demand pipeline uses target bond `BOND-001`, takes its settlement date from that bond's
input row, and evaluates yields `0.04`, `0.06` and `0.08`. These are configured with
`bond-engine.elasticity.target-bond-id` and `bond-engine.elasticity.candidate-yields`.

### Server mode

```shell
java -jar target/bond-engine.jar --bond-engine.mode=server
```

The API base path is `/api/v1`.

Health:

```shell
curl http://localhost:8080/api/v1/health
```

Supported conventions:

```shell
curl http://localhost:8080/api/v1/conventions
```

Price a bond:

```shell
curl -X POST http://localhost:8080/api/v1/price -H "Content-Type: application/json" -d "{\"bond\":{\"bondId\":\"PROMPT-4\",\"currency\":\"USD\",\"faceValue\":\"100000\",\"couponRate\":\"0.08\",\"couponFrequency\":2,\"issueDate\":\"2025-03-15\",\"firstCouponDate\":\"2025-09-15\",\"maturityDate\":\"2030-03-15\",\"dayCount\":\"ACT_ACT_ICMA\",\"couponPolicy\":\"FIXED_PER_PERIOD\",\"yieldConvention\":\"PERIODIC_COUPON_YIELD_STREET\",\"businessDayConvention\":\"UNADJUSTED\",\"calendarId\":\"TEST\",\"endOfMonth\":false,\"redemptionPer100\":\"100\"},\"settlementDate\":\"2026-03-15\",\"yield\":\"0.08\"}"
```

Solve yield from clean price:

```shell
curl -X POST http://localhost:8080/api/v1/yield -H "Content-Type: application/json" -d "{\"bond\":{\"bondId\":\"PROMPT-4\",\"currency\":\"USD\",\"faceValue\":\"100000\",\"couponRate\":\"0.08\",\"couponFrequency\":2,\"issueDate\":\"2025-03-15\",\"firstCouponDate\":\"2025-09-15\",\"maturityDate\":\"2030-03-15\",\"dayCount\":\"ACT_ACT_ICMA\",\"couponPolicy\":\"FIXED_PER_PERIOD\",\"yieldConvention\":\"PERIODIC_COUPON_YIELD_STREET\",\"businessDayConvention\":\"UNADJUSTED\",\"calendarId\":\"TEST\",\"endOfMonth\":false,\"redemptionPer100\":\"100\"},\"settlementDate\":\"2026-03-15\",\"cleanPrice\":\"100\"}"
```

Request future cash flows and accrued-interest day counts:

```shell
curl -X POST http://localhost:8080/api/v1/cashflows -H "Content-Type: application/json" -d "{\"bond\":{\"bondId\":\"PROMPT-4\",\"currency\":\"USD\",\"faceValue\":\"100000\",\"couponRate\":\"0.08\",\"couponFrequency\":2,\"issueDate\":\"2025-03-15\",\"firstCouponDate\":\"2025-09-15\",\"maturityDate\":\"2030-03-15\",\"dayCount\":\"ACT_ACT_ICMA\",\"couponPolicy\":\"FIXED_PER_PERIOD\",\"yieldConvention\":\"PERIODIC_COUPON_YIELD_STREET\",\"businessDayConvention\":\"UNADJUSTED\",\"calendarId\":\"TEST\",\"endOfMonth\":false,\"redemptionPer100\":\"100\"},\"settlementDate\":\"2026-03-15\"}"
```

Upload bonds for batch pricing:

```shell
curl -X POST http://localhost:8080/api/v1/batch -F "file=@data/sample_bonds.csv"
```

Fit demand elasticity and evaluate a candidate yield:

```shell
curl -X POST http://localhost:8080/api/v1/elasticity -H "Content-Type: application/json" -d "{\"observations\":[{\"issueId\":\"O1\",\"pricePer100\":\"100\",\"quantity\":\"1000\"},{\"issueId\":\"O2\",\"pricePer100\":\"101\",\"quantity\":\"900\"},{\"issueId\":\"O3\",\"pricePer100\":\"102\",\"quantity\":\"800\"}],\"candidateYields\":[\"0.04\"],\"bond\":{\"bondId\":\"PROMPT-4\",\"currency\":\"USD\",\"faceValue\":\"100000\",\"couponRate\":\"0.08\",\"couponFrequency\":2,\"issueDate\":\"2025-03-15\",\"firstCouponDate\":\"2025-09-15\",\"maturityDate\":\"2030-03-15\",\"dayCount\":\"ACT_ACT_ICMA\",\"couponPolicy\":\"FIXED_PER_PERIOD\",\"yieldConvention\":\"PERIODIC_COUPON_YIELD_STREET\",\"businessDayConvention\":\"UNADJUSTED\",\"calendarId\":\"TEST\",\"endOfMonth\":false,\"redemptionPer100\":\"100\"},\"settlementDate\":\"2026-03-15\"}"
```

API `BigDecimal` values are returned as JSON strings rounded to 10 decimal places; dates use
ISO `yyyy-MM-dd`. Invalid requests return HTTP 400, unsupported financial operations return
HTTP 422, and unexpected server errors return a generic HTTP 500 response.

The pricing CSV is deterministic for the same inputs and configuration. `run_summary.json`
also includes measured elapsed milliseconds, so that operational timing field can vary between
runs.

## Optional read-only results dashboard

The separate `frontend/` React application displays generated files only; it does not accept bond
inputs or trigger pricing. First run the default batch command above to generate files under
`output/`, then start the backend in server mode in another terminal:

```shell
java -jar target/bond-engine.jar --bond-engine.mode=server
```

In a third terminal run `cd frontend`, `npm ci`, and `npm run dev`, then open the Vite URL
(normally `http://localhost:5173`). The dashboard reads `pricing_results.csv`,
`elasticity_results.csv`, and `run_summary.json` through read-only `/api/v1/dashboard/outputs/*`
routes. Its refresh action only reloads those generated files. For a non-default development
backend port, set `VITE_API_PROXY_TARGET` in `frontend/.env.local`; production deployments can use
`VITE_API_BASE_URL` with appropriate same-origin routing or CORS. See
[frontend/README.md](frontend/README.md) for exact startup commands, tests, and limitations.
