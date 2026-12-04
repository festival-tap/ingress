# Festival Tap Ingress (`com.festivaltap:ingress-jdk` & `com.festivaltap:ingress-aws`)

Swappable pure-JDK and AWS Serverless inbound REST adapters for the **Festival Tap** platform (`festival-tap/ingress`), built on Java 24 (`release` `24`) and Apache Maven (`version` `1.0.0`) with zero external web frameworks, zero reflection JSON libraries, and zero compile-time coupling to `festival-tap/core` domain internals[cite: 1].

The repository is organized as a multi-module Maven reactor (`com.festivaltap:ingress`, packaging `pom`) with two deployable modules—`jdk` (`com.festivaltap:ingress-jdk`) and `aws` (`com.festivaltap:ingress-aws`)—sharing one fluent assembly API, one transport-neutral HTTP dispatcher and JSON codec, and one portable Technology Compatibility Kit (`IngressContractTest`) packaged as a `test-jar`[cite: 1].

---

## Table of Contents

- [Repository Inventory & File Map](#repository-inventory--file-map)
- [Architecture & Adapter Sandwich](#architecture--adapter-sandwich)
- [Fluent Entry Point & Realizations (`Jdk` vs. `AwsLambda`)](#fluent-entry-point--realizations-jdk-vs-awslambda)
- [REST Endpoint & Wire Translation Specification](#rest-endpoint--wire-translation-specification)
- [Error Translation (`FestivalException`, Validation & Routing)](#error-translation-festivalexception-validation--routing)
- [JPMS Modules, Packages & Build/Compiler Quirks](#jpms-modules-packages--buildcompiler-quirks)
- [Portable TCK Suite & Contract Verification](#portable-tck-suite--contract-verification)
- [Maven Build, Enforcer Rules & CI/CD](#maven-build-enforcer-rules--cicd)

---

## Repository Inventory & File Map

Every file in the repository dump (generated `2026-12-04T04:11:55Z`) and its role in the build and runtime architecture:

| File Path | Role & Key Symbols |
| :--- | :--- |
| `pom.xml` | Root aggregator POM (`com.festivaltap:ingress:1.0.0`, Java `24`, `maven.deploy.skip=true`), dependency/plugin management, GitHub Packages repositories/distribution, and global `maven-enforcer-plugin` rules[cite: 1]. |
| `.gitignore` | Ignores `target/`, Maven release/build artifacts, `*.log`, IntelliJ files (`.idea/`, `*.iml`, `*.ipr`, `*.iws`), `.DS_Store`, `create-modules.sh`, and `**/.ai/dump/output/repo-dump.txt`[cite: 1]. |
| `LICENSE` | Apache License, Version 2.0, January 2004[cite: 1]. |
| `README.md` | Project documentation (updated by this breadth review)[cite: 1]. |
| `.ai/dump/dump-code.sh` | Bash repository dump utility writing `.ai/dump/output/repo-dump.txt` or streaming `--stdout`, filtering `.git`, `target`, `.idea`, `.m2`, `node_modules`, `.mvn/wrapper`, binary/noise extensions, and non-text files[cite: 1]. |
| `.github/workflows/ci.yml` | GitHub Actions workflow (`CI — Ingress Build & Verification`) running JDK 24 Temurin and `mvn -B -U -s "${MAVEN_SETTINGS}" clean verify` on `push` and `pull_request` to `main`[cite: 1]. |
| `jdk/pom.xml` | Child POM for `com.festivaltap:ingress-jdk:1.0.0` (`maven.deploy.skip=false`), `test-jar` packaging of `com/festival/tap/ingress/tck/**`, `Automatic-Module-Name`, and AWS dependency ban rule[cite: 1]. |
| `jdk/src/main/java/module-info.java` | JPMS module `com.festivaltap.ingress.jdk` requiring transitive `com.festivaltap.core.ports` and `com.festivaltap.contract`, requiring `jdk.httpserver` and `java.net.http`, and exporting `com.festival.tap.ingress` and `com.festival.tap.ingress.http`[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/package-info.java` | Package Javadoc documenting the driving boundary, public types, usage patterns, and assembly flow[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/Ingress.java` | Public entry point `Ingress.using(P pipeline)` returning `UseCaseStage<P>` with `useCases(...)` for binding the four inbound ports[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/IngressPipeline.java` | Realization SPI interface declaring `<R> R assemble(TapCreationUseCase, TapListUseCase, TapEventIngressUseCase, TapUsageReportFetchingUseCase)`[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/Jdk.java` | Pure-JDK entry point `Jdk.httpServer(int port)` (validating `0..65535`) returning `JdkHttpServerPipeline`[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/TapHttpServer.java` | `AutoCloseable` HTTP server lifecycle interface (`start()`, `stop()`, `baseUri()`, `port()`, `close()`)[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/http/JsonCodec.java` | Custom recursive-descent JSON parser and serializer for `com.festivaltap.contract.dto` records and error payloads[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/http/TapHttpDispatcher.java` | Transport-neutral router, DTO mapper, spending calculator, and exception-to-HTTP translator (`HttpRequest`, `HttpResponse`, `dispatch(...)`)[cite: 1]. |
| `jdk/src/main/java/com/festival/tap/ingress/impl/JdkTapHttpServer.java` | Unexported pure-JDK `TapHttpServer` backed by `com.sun.net.httpserver.HttpServer` and `Executors.newVirtualThreadPerTaskExecutor()`[cite: 1]. |
| `jdk/src/test/java/com/festival/tap/ingress/aws/contract/InMemoryIngressFixture.java` | Stateful in-memory fixture implementing all four `festival-tap/ports` inbound use cases plus `internalError(...)` and failure injection[cite: 1]. |
| `jdk/src/test/java/com/festival/tap/ingress/aws/contract/IngressContractTest.java` | Abstract JUnit 5 TCK base class defining `WireResponse`, `fixture`, `resetRealization()`, `sendRequest(...)`, and four contract test methods[cite: 1]. |
| `jdk/src/test/java/com/festival/tap/ingress/aws/contract/JdkIngressContractTest.java` | JUnit 5 TCK subclass exercising `Jdk.httpServer(0)` over `java.net.http.HttpClient`[cite: 1]. |
| `aws/pom.xml` | Child POM for `com.festivaltap:ingress-aws:1.0.0` (`maven.deploy.skip=false`), `aws-lambda-java-*` dependencies, `ingress-jdk` `test-jar` test dependency, and JPMS compiler/surefire flags[cite: 1]. |
| `aws/src/main/java/module-info.java` | JPMS module `com.festivaltap.ingress.aws` requiring transitive `com.festivaltap.ingress.jdk`, requiring `com.festivaltap.core.ports`, `com.festivaltap.contract`, `aws.lambda.java.core`, and `aws.lambda.java.events`, and exporting `com.festival.tap.ingress.aws`[cite: 1]. |
| `aws/src/main/java/com/festival/tap/ingress/aws/AwsLambda.java` | AWS Lambda entry point `AwsLambda.apiGateway()` returning `ApiGatewayPipeline` (`IngressPipeline`)[cite: 1]. |
| `aws/src/main/java/com/festival/tap/ingress/aws/TapLambdaEndpoint.java` | `@FunctionalInterface` handler contract `APIGatewayProxyResponseEvent handleRequest(APIGatewayProxyRequestEvent event, Context context)`[cite: 1]. |
| `aws/src/main/java/com/festival/tap/ingress/aws/impl/ApiGatewayTapLambdaHandler.java` | Unexported `TapLambdaEndpoint` implementation adapting `APIGatewayProxyRequestEvent` to `TapHttpDispatcher` and building `APIGatewayProxyResponseEvent`[cite: 1]. |
| `aws/src/test/java/com/festival/tap/ingress/aws/contract/AwsLambdaIngressContractTest.java` | JUnit 5 TCK subclass invoking `AwsLambda.apiGateway()` directly via `APIGatewayProxyRequestEvent`[cite: 1]. |

---

## Architecture & Adapter Sandwich

`festival-tap/ingress` acts as a driving (primary) adapter in a hexagonal architecture[cite: 1]. It never imports `festival-tap/core` domain entities or aggregates; instead, it bridges two external contracts[cite: 1]:

```text
[ External Client / API Gateway / HTTP ]
       │  HTTP verb, /api/v1/dispenser path, JSON body (festival-tap/api-contract)
       ▼
[ Transport Realization: JdkTapHttpServer | ApiGatewayTapLambdaHandler ]
       │  HttpRequest(method, path, body)
       ▼
[ TapHttpDispatcher + JsonCodec ]
       │  CreateTapCommand | TapEventCommand | FetchUsageReportCommand | findAll()
       ▼
[ Inbound Ports: festival-tap/ports (TapCreationUseCase, TapListUseCase,
                  TapEventIngressUseCase, TapUsageReportFetchingUseCase) ]
```

| Layer / Contract | Coordinates or Package | Responsibility in `festival-tap/ingress` |
| :--- | :--- | :--- |
| **Wire / API Contract** | `com.festivaltap:api-contract` (`com.festivaltap.contract.dto.*`) | Defines `ApiCreateDispenserRequest`, `ApiStatusChangeRequest`, `ApiDispenser`, `ApiUsageLine`, `ApiSpendingResponse`, and `ApiErrorResponse`[cite: 1]. |
| **Inbound Port Contract** | `com.festivaltap:ports` (`com.festival.tap.core.ports.*`) | Defines inbound use cases (`TapCreationUseCase`, `TapListUseCase`, `TapEventIngressUseCase`, `TapUsageReportFetchingUseCase`), commands (`CreateTapCommand`, `TapEventCommand`, `FetchUsageReportCommand`), port DTOs (`TapDto`, `TapUsageReportDto`, `PourSessionDto`), and `FestivalException` / `PortErrorCategory`[cite: 1]. |
| **Shared Translation Core** | `com.festival.tap.ingress.http` | Routes HTTP requests (`TapHttpDispatcher`), parses/serializes JSON without reflection (`JsonCodec`), computes session spend, and translates exceptions[cite: 1]. |
| **Runtime Realizations** | `com.festival.tap.ingress` (`Jdk`) & `com.festival.tap.ingress.aws` (`AwsLambda`) | Expose swappable `IngressPipeline` implementations (`TapHttpServer` and `TapLambdaEndpoint`) backed by unexported `.impl` classes[cite: 1]. |

---

## Fluent Entry Point & Realizations (`Jdk` vs. `AwsLambda`)

### Fluent Assembly API (`Ingress` & `IngressPipeline`)

`Ingress.using(P pipeline)` checks that `pipeline` is non-null and returns `Ingress.UseCaseStage<P>`[cite: 1]. Calling `useCases(createTapUseCase, listTapsUseCase, tapEventUseCase, usageReportUseCase)` validates that all four inbound use cases are non-null and delegates to `pipeline.assemble(...)`[cite: 1].

```java
// 1. Pure-JDK HTTP server on an ephemeral port (0) with Java 24 virtual threads
try (TapHttpServer server = Ingress.using(Jdk.httpServer(0))
        .useCases(createTapUseCase, listTapsUseCase, tapEventUseCase, usageReportUseCase)
        .start()) {
    URI base = server.baseUri(); // e.g., http://localhost:<boundPort>
}

// 2. AWS Lambda API Gateway proxy endpoint
TapLambdaEndpoint endpoint = Ingress.using(AwsLambda.apiGateway())
        .useCases(createTapUseCase, listTapsUseCase, tapEventUseCase, usageReportUseCase);
```

### Realization Comparison

| Aspect | `Jdk.httpServer(int port)` (`ingress-jdk`) | `AwsLambda.apiGateway()` (`ingress-aws`) |
| :--- | :--- | :--- |
| **Entry Point** | `com.festival.tap.ingress.Jdk.httpServer(port)` (rejects `port < 0 \|\| port > 65535` with `IllegalArgumentException`)[cite: 1]. | `com.festival.tap.ingress.aws.AwsLambda.apiGateway()` returning `AwsLambda.ApiGatewayPipeline`[cite: 1]. |
| **Returned Handle** | `TapHttpServer` (`AutoCloseable`): `start()` (returns `this`), `stop()`, `close()`, `baseUri()` (`http://localhost:<port>`), `port()`[cite: 1]. | `TapLambdaEndpoint` (`@FunctionalInterface`): `handleRequest(APIGatewayProxyRequestEvent, Context)` returning `APIGatewayProxyResponseEvent`[cite: 1]. |
| **Underlying Implementation** | `com.festival.tap.ingress.impl.JdkTapHttpServer` using `com.sun.net.httpserver.HttpServer` (`backlog = 0`, root context `"/"`) and `Executors.newVirtualThreadPerTaskExecutor()`[cite: 1]. | `com.festival.tap.ingress.aws.impl.ApiGatewayTapLambdaHandler` reading `httpMethod`, `path`, and `body` from `APIGatewayProxyRequestEvent` (handling `null` event safely)[cite: 1]. |
| **Response Headers & Body** | Sets `Content-Type: <contentType>; charset=UTF-8` when `contentType != null`; uses `sendResponseHeaders(statusCode, -1)` with no body stream for `204` or empty byte arrays[cite: 1]. | Sets `statusCode`, `body` (`""` if null), and `Map.of("Content-Type", response.contentType() + "; charset=UTF-8")` when `response.contentType() != null`[cite: 1]. |

---

## REST Endpoint & Wire Translation Specification

`TapHttpDispatcher.dispatch(HttpRequest)` normalizes `request.method()` to uppercase (`""` if null) and strips query parameters (`?` and everything after) from `request.path()` before matching routes[cite: 1].

### Route & Port Table

| HTTP Method & Path | Inbound Port Invocation | Success Status & `Content-Type` | Response Payload & Wire Mapping |
| :--- | :--- | :--- | :--- |
| `POST /api/v1/dispenser` | `createTapUseCase.create(new CreateTapCommand(wireReq.flowVolume()))`[cite: 1] | `201` (`application/json`)[cite: 1] | Parses required `flow_volume` (number or non-blank numeric string) via `JsonCodec.parseCreateRequest`. Projects `TapDto` into `ApiDispenser(dto.id(), dto.flowVolume(), null, null, null, null)` and serializes `id` and `flow_volume` (plus `null` JSON fields for unmodeled wire fields)[cite: 1]. |
| `GET /api/v1/dispenser` | `listTapsUseCase.findAll()`[cite: 1] | `200` (`application/json`)[cite: 1] | Maps each `TapDto` via `toApiDispenser` and serializes as a JSON array `[...]`[cite: 1]. |
| `PUT /api/v1/dispenser/{id}/status` | `tapEventUseCase.registerTapState(new TapEventCommand(UUID.randomUUID().toString(), statusId, wireReq.status(), wireReq.updatedAt().toInstant()))`[cite: 1] | `204` (`contentType = null`, body `""`)[cite: 1] | Parses required non-blank `status` and ISO-8601 `updated_at` (`OffsetDateTime.parse`) via `JsonCodec.parseStatusChangeRequest`. Extracts `{id}` from between `/api/v1/dispenser/` and `/status`, rejects segments containing `/` or blank after UTF-8 `URLDecoder.decode`, and generates a fresh `UUID` for `eventId`[cite: 1]. |
| `GET /api/v1/dispenser/{id}/spending` | `usageReportUseCase.fetchReportFor(new FetchUsageReportCommand(spendingId))`[cite: 1] | `200` (`application/json`)[cite: 1] | Extracts `{id}` between `/api/v1/dispenser/` and `/spending` (UTF-8 decoded, non-blank, no `/`). Projects `TapUsageReportDto` and `PourSessionDto` items into `ApiSpendingResponse` (`amount` and `usages`)[cite: 1]. |

### Spending Calculation & JSON Formatting Details

- **Per-session spend formula in `TapHttpDispatcher.toApiSpendingResponse`:** For each `PourSessionDto`, `effectiveEnd` is `closedAt` if non-null, otherwise `report.snapshotAt()` (or `Instant.now()` if `snapshotAt` is null)[cite: 1]. If `openedAt != null` and `effectiveEnd.isAfter(openedAt)`, elapsed whole seconds are `Duration.between(openedAt, effectiveEnd).getSeconds()` (otherwise `0L`), and session spend is `seconds * session.tapFlowVolume() * session.beerPrice()`[cite: 1].
- **Total spend:** Sums non-null `line.totalSpent()` values across all `ApiUsageLine` entries into `ApiSpendingResponse.amount()`[cite: 1].
- **Date-time serialization (`JsonCodec.formatOffsetDateTime`):** Converts non-null `OffsetDateTime` values with `withOffsetSameInstant(ZoneOffset.UTC).toString()` and escapes as a JSON string (`Instant` session bounds are converted via `.atOffset(ZoneOffset.UTC)`)[cite: 1].
- **Strict JSON parser (`JsonCodec.Parser`):** Parses objects, arrays, strings (including `\"`, `\\`, `\/`, `\b`, `\f`, `\n`, `\r`, `\t`, and `\uXXXX`), `true`, `false`, `null`, and numbers (`BigDecimal`), rejecting empty/blank bodies, trailing tokens, non-object roots, and malformed literals or escapes[cite: 1].

---

## Error Translation (`FestivalException`, Validation & Routing)

`TapHttpDispatcher.dispatch(...)` catches exceptions in order and serializes an `ApiErrorResponse` (`error`, `message`, `statusCode`, `timestamp` in `ZoneOffset.UTC`) with HTTP status `application/json`:

| Caught Exception / Condition | HTTP Status | Wire `error` Value | Wire `message` & `timestamp` |
| :--- | :--- | :--- | :--- |
| Unmatched method or path | `404`[cite: 1] | `"NOT_FOUND"`[cite: 1] | `"No route matches " + method + " " + rawPath`; `OffsetDateTime.now(ZoneOffset.UTC)`[cite: 1] |
| `FestivalException` with `PortErrorCategory.INVALID_INPUT` | `400`[cite: 1] | `ex.errorCode()`[cite: 1] | `ex.getMessage()`; `OffsetDateTime.now(ZoneOffset.UTC)`[cite: 1] |
| `FestivalException` with `PortErrorCategory.NOT_FOUND` | `404`[cite: 1] | `ex.errorCode()`[cite: 1] | `ex.getMessage()`; `OffsetDateTime.now(ZoneOffset.UTC)`[cite: 1] |
| `FestivalException` with `PortErrorCategory.CONFLICT` | `409`[cite: 1] | `ex.errorCode()`[cite: 1] | `ex.getMessage()`; `OffsetDateTime.now(ZoneOffset.UTC)`[cite: 1] |
| `FestivalException` with `PortErrorCategory.INTERNAL_ERROR` or `null` | `500`[cite: 1] | `ex.errorCode()`[cite: 1] | `ex.getMessage()`; `OffsetDateTime.now(ZoneOffset.UTC)`[cite: 1] |
| `IllegalArgumentException` or `DateTimeParseException` | `400`[cite: 1] | `"INVALID_TAP_COMMAND"`[cite: 1] | `ex.getMessage()`; `OffsetDateTime.now(ZoneOffset.UTC)`[cite: 1] |
| Any other `Exception` | `500`[cite: 1] | `"INTERNAL_ERROR"`[cite: 1] | `ex.getMessage()`; `OffsetDateTime.now(ZoneOffset.UTC)`[cite: 1] |

---

## JPMS Modules, Packages & Build/Compiler Quirks

### Module Declarations

1. **`com.festivaltap.ingress.jdk` (`jdk/src/main/java/module-info.java`):**
  - `requires transitive com.festivaltap.core.ports;`[cite: 1]
  - `requires transitive com.festivaltap.contract;`[cite: 1]
  - `requires jdk.httpserver;` and `requires java.net.http;`[cite: 1]
  - `exports com.festival.tap.ingress;` and `exports com.festival.tap.ingress.http;` (`com.festival.tap.ingress.impl` is unexported)[cite: 1].
2. **`com.festivaltap.ingress.aws` (`aws/src/main/java/module-info.java`):**
  - `requires transitive com.festivaltap.ingress.jdk;`[cite: 1]
  - `requires com.festivaltap.core.ports;`, `requires com.festivaltap.contract;`, `requires aws.lambda.java.core;`, `requires aws.lambda.java.events;`[cite: 1]
  - `exports com.festival.tap.ingress.aws;` (`com.festival.tap.ingress.aws.impl` is unexported)[cite: 1].

### Important Current Codebase Details to Note During Maintenance

- **Test package path vs. TCK `test-jar` filter:** In `jdk/pom.xml`, the `package-tck-test-jar` execution of `maven-jar-plugin` includes `com/festival/tap/ingress/tck/**`, whereas the current test classes (`InMemoryIngressFixture`, `IngressContractTest`, `JdkIngressContractTest`) live under `jdk/src/test/java/com/festival/tap/ingress/aws/contract/` (and `AwsLambdaIngressContractTest` lives in `aws/src/test/java/com/festival/tap/ingress/aws/contract/`)[cite: 1].
- **`aws/pom.xml` JPMS flags:** Both `maven-compiler-plugin` (`<fork>true</fork>`) and `maven-surefire-plugin` pass `--patch-module com.festivaltap.ingress.jdk=${project.parent.basedir}/jdk/target/ingress-jdk-1.0.0-tests.jar`, `--add-reads com.festivaltap.ingress.aws=com.festivaltap.ingress.jdk`, and `--add-exports com.festivaltap.ingress.jdk/com.festival.tap.ingress.aws.tck=com.festivaltap.ingress.aws`[cite: 1].
- **Automatic module names:** Both `jdk/pom.xml` and `aws/pom.xml` set `<Automatic-Module-Name>` in jar manifests (`com.festivaltap.ingress.jdk` and `com.festivaltap.ingress.aws`), while `module-info.java` declares the same names (`com.festivaltap.ingress.jdk` and `com.festivaltap.ingress.aws`)[cite: 1].

---

## Portable TCK Suite & Contract Verification

`IngressContractTest` provides a realization-neutral JUnit 5 suite backed by `InMemoryIngressFixture` (which simulates tap creation with sequential IDs `tap-1`, `tap-2`, ..., `open`/`close` state transitions, `12.25` beer price per session, snapshot `2026-12-02T10:00:00Z`, and one-shot `failNextWith(...)` failure injection)[cite: 1].

| Test Suite | Transport Under Test | Assertions Covered |
| :--- | :--- | :--- |
| `JdkIngressContractTest` | Real HTTP requests via `java.net.http.HttpClient` against `Jdk.httpServer(0)` on `localhost`[cite: 1]. | `201` on `POST /api/v1/dispenser` and `200` JSON array on `GET /api/v1/dispenser`; `204` empty body on `open` and `close` transitions plus `200` spending calculation (`10s * 0.5 * 12.25 = 61.25` for `amount` and `total_spent`) on `GET /api/v1/dispenser/tap-1/spending`; `400` (`INVALID_TAP_COMMAND`), `404` (`TAP_NOT_FOUND`), `409` (`TAP_ALREADY_OPEN`), `500` (`CORRUPTED_EVENT_STREAM`), and `404` on unknown routes[cite: 1]. |
| `AwsLambdaIngressContractTest` | Direct invocation of `AwsLambda.apiGateway()` (`TapLambdaEndpoint.handleRequest`) using `APIGatewayProxyRequestEvent`[cite: 1]. | Runs the exact same `IngressContractTest` suite to verify behavioral parity between the AWS Lambda adapter and the pure-JDK HTTP server[cite: 1]. |

---

## Maven Build, Enforcer Rules & CI/CD

### Local Commands

Requires **JDK 24+** and **Maven 3.9+** (plus access to GitHub Packages `com.festivaltap:ports:1.0.0` and `com.festivaltap:api-contract:1.0.0` when resolving remote dependencies)[cite: 1].

```bash
# Run compiler, enforcer rules, unit/TCK tests, and package artifacts
mvn clean verify

# Install artifacts into local Maven repository (~/.m2/repository)
mvn clean install

# Optional: generate a local repository dump under .ai/dump/output/repo-dump.txt
./.ai/dump/dump-code.sh
```

### Enforcer Rules & Deployment Behavior

- **Global Enforcer (`pom.xml`):** Enforces `requireReleaseVersion` (disallowing `SNAPSHOT` versions), `requireJavaVersion` `[24,)`, and transitive `bannedDependencies` excluding `com.festivaltap:core`, `org.springframework:*`, `org.springframework.boot:*`, `io.micronaut:*`, `io.quarkus:*`, `com.fasterxml.jackson.*:*`, `com.google.code.gson:*`, `jakarta.servlet:*`, and `jakarta.ws.rs:*`[cite: 1].
- **JDK Module Enforcer (`jdk/pom.xml`):** Additionally bans transitive `com.amazonaws:*` and `software.amazon.awssdk:*` in `ingress-jdk`[cite: 1].
- **Deployment Skip Flags:** Root `pom.xml` sets `<maven.deploy.skip>true</maven.deploy.skip>`, while `jdk/pom.xml` and `aws/pom.xml` override `<maven.deploy.skip>false</maven.deploy.skip>` so `ingress-jdk` (with its `tests` `test-jar`) and `ingress-aws` target `https://maven.pkg.github.com/festival-tap/ingress` without deploying the parent aggregator POM[cite: 1].
- **GitHub Actions CI (`.github/workflows/ci.yml`):** Triggers on `push` and `pull_request` to `main` (with concurrency cancellation per `github.ref`), sets up Temurin JDK 24, writes a temporary Maven `settings.xml` with `GITHUB_ACTOR` and `GITHUB_TOKEN` for `github`, `github-festival-tap-ports`, and `github-festival-tap-api-contract`, and runs `mvn -B -U -s "\${MAVEN_SETTINGS}" clean verify`[cite: 1].