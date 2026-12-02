/**
 * Public entry point and transport abstractions for the {@code com.festival.tap.ingress}
 * driving adapter layer in the Festival Tap hexagonal architecture.
 *
 * <h2>Role in the Architecture</h2>
 * <p>This package sits at the outer driving boundary of {@code festival-tap/ingress}.
 * Callers wire inbound use cases from {@code festival-tap/ports} into a transport
 * realization without coupling to {@code festival-tap/core} domain internals or
 * reflection-heavy frameworks.</p>
 *
 * <h2>Types Provided to Clients</h2>
 * <ul>
 *   <li>{@link com.festival.tap.ingress.Ingress} — Fluent entry point starting with
 *       {@link com.festival.tap.ingress.Ingress#using(IngressPipeline)} and binding the
 *       four inbound use cases ({@code TapCreationUseCase}, {@code TapListUseCase},
 *       {@code TapEventIngressUseCase}, and {@code TapUsageReportFetchingUseCase}) via
 *       {@link com.festival.tap.ingress.Ingress.UseCaseStage#useCases}.</li>
 *   <li>{@link com.festival.tap.ingress.IngressPipeline} — Realization SPI implemented by
 *       transport pipelines so {@link com.festival.tap.ingress.Ingress} can assemble a
 *       transport-specific handle uniformly across runtimes.</li>
 *   <li>{@link com.festival.tap.ingress.Jdk} — Pure-JDK realization factory exposing
 *       {@link com.festival.tap.ingress.Jdk#httpServer(int)} for local, test, or
 *       embedded execution without AWS dependencies.</li>
 *   <li>{@link com.festival.tap.ingress.TapHttpServer} — Lifecycle and address handle
 *       ({@code start()}, {@code stop()}, {@code close()}, {@code baseUri()}, and
 *       {@code port()}) implementing {@link java.lang.AutoCloseable} for deterministic
 *       startup and teardown (including ephemeral port {@code 0}).</li>
 * </ul>
 *
 * <h2>What Clients Use It For &amp; How They Use It</h2>
 * <p>Composition roots, integration/contract test suites, and local harnesses use this
 * package to expose the {@code /api/v1/dispenser} REST endpoints over a transport
 * runtime while keeping domain and persistence assemblies outside the ingress module.</p>
 * <ul>
 *   <li><strong>Local &amp; Test HTTP Server ({@code Jdk.httpServer}):</strong> Pass
 *       {@code Jdk.httpServer(0)} (for an OS-assigned ephemeral port) or a specific port
 *       into {@link com.festival.tap.ingress.Ingress#using(IngressPipeline)}, supply the
 *       four inbound use-case implementations, call {@code start()} to listen on virtual
 *       threads, and use try-with-resources or {@code close()} / {@code stop()} to tear
 *       down cleanly after requests or tests complete.</li>
 *   <li><strong>Swapping Realizations Across Runtimes:</strong> Keep the
 *       {@code Ingress.using(...).useCases(...)} call structure identical when switching
 *       between local/embedded JDK HTTP execution and other {@link IngressPipeline}
 *       realizations (such as AWS Lambda / API Gateway in {@code com.festival.tap.ingress.aws}).</li>
 *   <li><strong>Boundary Discipline:</strong> Supply implementations of the inbound ports
 *       from {@code com.festival.tap.core.ports.in}; callers do not instantiate HTTP
 *       handlers or wire DTO codecs directly from this package, as request routing, JSON
 *       serialization, and {@code FestivalException} translation are handled internally
 *       via {@code com.festival.tap.ingress.http.TapHttpDispatcher} and unexported
 *       {@code .impl} classes.</li>
 * </ul>
 *
 * <h2>Implementation Overview</h2>
 * <p>Client calls flow through a lightweight, zero-framework assembly chain:</p>
 * <ol>
 *   <li><strong>Fluent Assembly:</strong> {@link com.festival.tap.ingress.Ingress#using(IngressPipeline)}
 *       validates non-null arguments and delegates construction to
 *       {@link com.festival.tap.ingress.IngressPipeline#assemble}.</li>
 *   <li><strong>JDK Server Realization:</strong> {@link com.festival.tap.ingress.Jdk#httpServer(int)}
 *       validates the TCP port range ({@code 0..65535}) and returns a
 *       {@link com.festival.tap.ingress.Jdk.JdkHttpServerPipeline} backed by
 *       {@code com.festival.tap.ingress.impl.JdkTapHttpServer}.</li>
 *   <li><strong>Transport &amp; Dispatch Separation:</strong> The concrete server implementation
 *       resides in the unexported {@code com.festival.tap.ingress.impl} package, wrapping
 *       {@code com.sun.net.httpserver.HttpServer} with a Java virtual-thread executor
 *       ({@code Executors.newVirtualThreadPerTaskExecutor()}) and delegating HTTP request
 *       routing, wire DTO translation, and exception mapping to
 *       {@code com.festival.tap.ingress.http.TapHttpDispatcher}.</li>
 * </ol>
 */
package com.festival.tap.ingress;