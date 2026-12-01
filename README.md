# Festival Tap Ingress (`com.festivaltap:ingress-jdk` & `com.festivaltap:ingress-aws`)

Swappable pure-JDK and AWS Serverless inbound REST adapters for the **Festival Tap** platform, designed after the **sugarcoat-labs** engine architecture (`persistence-engines-core` / `persistence-engines-dynamodb`).

The system is split into two JPMS-encapsulated realizations sharing **one behavioral contract and one portable Technology Compatibility Kit (TCK)**:

1. **Base JDK Module (`com.festivaltap:ingress-jdk`, module `com.festivaltap.ingress`):** Pure Java 24 (`java.base` + `jdk.httpserver`). Defines the public fluent entry point (`Ingress.using(...)`), transport-neutral HTTP/REST router and JSON codec, abstract TCK contract test suites (packaged as a `test-jar`), and the virtual-thread `Jdk.httpServer(...)` realization.
2. **AWS Serverless Module (`com.festivaltap:ingress-aws`, module `com.festivaltap.ingress.aws`):** Depends via `requires transitive` on the base JDK module, encapsulates AWS Lambda / API Gateway wiring in an unexported `.impl` package, and executes the inherited TCK `test-jar` suites against real AWS event payloads to prove 100% behavioral parity.

---

## Table of Contents

- [Two Complementary Contracts (The Adapter Sandwich)](#two-complementary-contracts-the-adapter-sandwich)
- [Core Architectural Decisions & Sugarcoat Engine Alignment](#core-architectural-decisions--sugarcoat-engine-alignment)
- [Swappable Realizations (`Jdk` vs. `AwsLambda`)](#swappable-realizations-jdk-vs-awslambda)
- [REST Endpoint to Port Mapping](#rest-endpoint-to-port-mapping)
- [HTTP Error Translation (`FestivalException` -> `ApiErrorResponse`)](#http-error-translation-festivalexception---apierrorresponse)
- [Package Structure & JPMS Isolation](#package-structure--jpms-isolation)
- [Portable TCK Strategy & Verification](#portable-tck-strategy--verification)
- [Building & CI/CD](#building--cicd)

---

## Two Complementary Contracts (The Adapter Sandwich)

`festival-tap/ingress` never imports or inspects `festival-tap/core` domain classes. Instead, both the JDK and AWS realizations bridge two explicit, non-overlapping contracts:

```text
[ External Client / UI ]  <-- Swagger / OpenAPI (api-contract) -->  [ festival-tap/ingress ]  <-- Java SPI (ports) -->  [ Domain Core ]
```

| Contract | Repository | Scope | Responsibility |
| :--- | :--- | :--- | :--- |
| **Protocol Contract** | `festival-tap/api-contract` | **Outer Wire (HTTP / JSON)** | URL paths (`/api/v1/dispenser...`), HTTP verbs, headers, JSON field names, and HTTP status codes. |
| **Application Contract** | `festival-tap/ports` | **Inner Hexagon Wall (Java)** | Inbound use-case interfaces (`in`), passive command records (`in.command`), boundary DTOs (`dto`), and `FestivalException` categories. |

---

## Core Architectural Decisions & Sugarcoat Engine Alignment

### 1. One Behavioral Contract, Many Technology Realizations
Following `persistence-engines-core` -> `persistence-engines-dynamodb`:
- **Base Module Owns Contracts & TCK:** The pure-JDK module defines the public ingress contracts, shared HTTP/REST dispatch semantics, and `abstract class` TCK suites (`<classifier>tests</classifier>`, `<type>test-jar</type>`).
- **AWS Module Reuses Everything Common:** `ingress-aws` does not redefine routing rules, DTO codecs, error mappings, or behavioral test suites. It plugs into `Ingress.using(...)`, implements the AWS Lambda transport adapter in an unexported `.impl` package, and inherits the base TCK suites.

### 2. Fluent Pipeline Entry Point (`Ingress.using(...)`)
Applications and composition roots (`cloud-deploy`) wire inbound use cases uniformly regardless of runtime target:

```java
// Pure-JDK local / test realization (ephemeral port on virtual threads)
TapHttpServer server = Ingress.using(Jdk.httpServer(0))
        .useCases(tapCreation, tapList, tapEventIngress, tapUsageReport)
        .start();

// AWS Serverless Lambda realization (API Gateway HTTP/REST event handler)
TapLambdaEndpoint lambda = Ingress.using(AwsLambda.apiGateway())
        .useCases(tapCreation, tapList, tapEventIngress, tapUsageReport)
        .build();
```

### 3. Zero-Framework & Zero-Core Coupling
- **Zero Frameworks:** Spring Boot, Micronaut, Quarkus, Jakarta Servlet/JAX-RS, and reflection-heavy serialization frameworks (Jackson/Gson) are strictly banned via `maven-enforcer-plugin`.
- **Zero Core Coupling:** `festival-tap/core` is excluded from compile scope; `ingress` depends solely on `com.festivaltap:ports` (`com.festivaltap.core.ports`) for domain interaction.
- **Cold-Start Budget:** Avoiding reflection and framework classpath scanning keeps AWS Lambda cold starts near **~150 ms**.

### 4. Strict JPMS Encapsulation & Namespace Isolation
- **Unexported `.impl` Packages:** Concrete server and Lambda handler classes reside in unexported `.impl` subpackages (`com.festival.tap.ingress.impl` and `com.festival.tap.ingress.aws.impl`). Consumers interact exclusively with exported public entry points and interfaces.
- **No Split Packages:**
  - `festival-tap/ports` owns `com.festival.tap.core.ports.*`
  - `ingress-jdk` owns `com.festival.tap.ingress.*`
  - `ingress-aws` owns `com.festival.tap.ingress.aws.*` (never declaring classes in `com.festival.tap.ingress` directly, avoiding JPMS split-package errors).

---

## Swappable Realizations (`Jdk` vs. `AwsLambda`)

Both realizations delegate to a shared, transport-neutral `TapHttpDispatcher` (route matching, JSON codec, DTO projection, and `FestivalException` translation) so local JDK execution matches AWS Lambda behavior without drift:

- **`Jdk.httpServer(port)` (`com.festivaltap:ingress-jdk`):**
  - Wraps `com.sun.net.httpserver.HttpServer` backed by `Executors.newVirtualThreadPerTaskExecutor()`.
  - Supports ephemeral port binding (`0`) and deterministic `AutoCloseable` lifecycle hooks for sub-second unit tests, Pact provider verification, and `user-stories` cURL suites without Docker or Testcontainers.
- **`AwsLambda.apiGateway()` (`com.festivaltap:ingress-aws`):**
  - Adapts AWS API Gateway proxy/HTTP events into the shared `TapHttpDispatcher` request/response model and returns API Gateway responses using lightweight `aws-lambda-java-core` and `aws-lambda-java-events` types.

---

## REST Endpoint to Port Mapping

Implements the `Beer Tap Dispenser API` (`v1.0.0`, base path `/api/v1`) defined in `festival-tap/api-contract`:

| HTTP Method & Path | `operationId` | Inbound Port Call | Success Response | Error Responses |
| :--- | :--- | :--- | :--- | :--- |
| `POST /api/v1/dispenser` | `createTap` | `TapCreationUseCase.create(CreateTapCommand)` | `201 Created` (`ApiDispenser`) | `400` (`ApiErrorResponse`) |
| `GET /api/v1/dispenser` | `listTaps` | `TapListUseCase.findAll()` | `200 OK` (`ApiDispenser[]`) | `500` (`ApiErrorResponse`) |
| `PUT /api/v1/dispenser/{id}/status` | `changeTapStatus` | `TapEventIngressUseCase.registerTapState(TapEventCommand)` | `204 No Content` (empty body) | `400`, `404`, `409` (`ApiErrorResponse`) |
| `GET /api/v1/dispenser/{id}/spending` | `getTapSpending` | `TapUsageReportFetchingUseCase.fetchReportFor(FetchUsageReportCommand)` | `200 OK` (`ApiSpendingResponse`) | `400`, `404` (`ApiErrorResponse`) |

### Wire Translation Rules
- **Dispenser Identifiers (`{id}`):** Accepts any valid non-blank path segment (UUID, MAC, IMEI, PPID, Serial Number) and delegates domain ID validation to `ports` / `core`.
- **Event ID Generation:** On `PUT /api/v1/dispenser/{id}/status`, maps `status` and ISO-8601 `updated_at` into `TapEventCommand` alongside a generated UUID `eventId`.
- **Usage & Spending Projection:** Translates `TapUsageReportDto` and its `PourSessionDto` items into `ApiSpendingResponse` (`amount` + `usages` array with `opened_at`, optional `closed_at`, `flow_volume`, and `total_spent`).

---

## HTTP Error Translation (`FestivalException` -> `ApiErrorResponse`)

`TapHttpDispatcher` catches `FestivalException` at the boundary and maps `PortErrorCategory` to HTTP status codes, serializing `ApiErrorResponse` (`error`, `message`, `statusCode`, `timestamp`):

| `PortErrorCategory` | Boundary Exception | HTTP Status | Wire `error` Field |
| :--- | :--- | :--- | :--- |
| `INVALID_INPUT` | `InvalidTapCommandException` | `400 Bad Request` | `ex.errorCode()` (e.g., `INVALID_TAP_COMMAND`) |
| `NOT_FOUND` | `TapNotFoundException` | `404 Not Found` | `ex.errorCode()` (e.g., `TAP_NOT_FOUND`) |
| `CONFLICT` | `TapConflictException` | `409 Conflict` | `ex.errorCode()` (e.g., `TAP_ALREADY_OPEN`, `TAP_ALREADY_CLOSED`, `SEQUENCE_CONFLICT`) |
| `INTERNAL_ERROR` | `FestivalException` (fallback) | `500 Internal Server Error` | `ex.errorCode()` (e.g., `CORRUPTED_EVENT_STREAM`) |

---

## Package Structure & JPMS Isolation

### Base JDK Module (`com.festivaltap.ingress`)
```text
com.festival.tap.ingress                  # Exported: Ingress, IngressPipeline, Jdk, TapHttpServer
├── http                                  # Exported (or shared): TapHttpDispatcher, JsonCodec
└── impl                                  # Unexported: JdkTapHttpServer (jdk.httpserver + virtual threads)

# Test-JAR (com.festivaltap:ingress-jdk:tests)
com.festival.tap.ingress.tck              # Abstract contract suites (IngressContractTest)
```

### AWS Serverless Module (`com.festivaltap.ingress.aws`)
```text
com.festival.tap.ingress.aws              # Exported: AwsLambda pipeline entry point & TapLambdaEndpoint
└── impl                                  # Unexported: ApiGatewayTapLambdaHandler

# Test Scope (inherits com.festivaltap:ingress-jdk:tests)
com.festival.tap.ingress.tck              # AwsLambdaIngressContractTest extends IngressContractTest
```

---

## Portable TCK Strategy & Verification

1. **Abstract Contract Suites (`IngressContractTest`):**
- Defined in `ingress-jdk` (`src/test/java/com/festival/tap/ingress/tck/`) and published in the `test-jar`.
- Verifies all four `/api/v1/dispenser` routes, JSON schema formatting, `204` empty-body semantics, and `400` / `404` / `409` / `500` `ApiErrorResponse` mappings via abstract transport hooks (`sendRequest(...)`, `resetIngress()`).
2. **Realization Verification:**
- **JDK Suite (`JdkIngressContractTest extends IngressContractTest`):** Executes over real HTTP sockets against `Jdk.httpServer(0)` in milliseconds.
- **AWS Suite (`AwsLambdaIngressContractTest extends IngressContractTest`):** Invokes the AWS Lambda handler directly with API Gateway request events and asserts identical status codes, headers, and JSON payloads.
3. **Consumer-Driven Pact Verification:**
- Boots `Jdk.httpServer(0)` wired to deterministic `ports.in` stubs to verify `pact.json` contracts published by `festival-tap/ui`.

---

## Building & CI/CD

Requires **JDK 24+** and **Maven 3.9+**.

```bash
# Build, run TCK & Pact verification, and package main + test-jar artifacts
mvn clean verify

# Install locally (~/.m2/repository)
mvn clean install
```

### Artifact Publication (2 Packages, Not 3)

Only **two** Maven packages are published to GitHub Packages (`https://maven.pkg.github.com/festival-tap/ingress`): **`com.festivaltap:ingress-jdk`** (including its `tests` `test-jar` classifier) and **`com.festivaltap:ingress-aws`**. The root aggregator (`com.festivaltap:ingress`) sets `<maven.deploy.skip>true</maven.deploy.skip>` so the parent POM is never published as a third package.

- **Pull Requests to `main`:** Runs `mvn -B clean verify` across both JDK and AWS realizations, enforcing JPMS boundaries and `maven-enforcer-plugin` rules.
- **Pushes to `main`:** Publishes `com.festivaltap:ingress-jdk` (including its TCK `test-jar`) and `com.festivaltap:ingress-aws` release artifacts to GitHub Packages (`https://maven.pkg.github.com/festival-tap/ingress`).