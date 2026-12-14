package com.festival.tap.ingress.aws.contract;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Portable Technology Compatibility Kit (TCK) contract test suite for
 * {@code festival-tap/ingress}.
 *
 * <p>Provides a transport-agnostic specification of the {@code /api/v1/dispenser}
 * REST ingress contract, including routing, wire DTO serialization, HTTP status
 * codes, empty {@code 204} responses, and translation of {@code FestivalException}
 * categories and validation failures into wire error responses. Subclasses supply
 * concrete transport adapters (such as the pure-JDK HTTP server or AWS Lambda
 * API Gateway handler) via {@link #resetRealization()} and
 * {@link #sendRequest(String, String, String)} to prove behavioral parity
 * across realizations.</p>
 *
 * <h2>Contract &amp; Realization Hooks</h2>
 * <ul>
 *   <li>{@link #setUpContractFixture()} — Resets {@link #fixture} and invokes
 *       {@link #resetRealization()} before each test case.</li>
 *   <li>{@link #resetRealization()} — Abstract hook to recreate or reset the
 *       transport realization bound to {@link #fixture}.</li>
 *   <li>{@link #sendRequest(String, String, String)} — Abstract transport hook
 *       that dispatches an HTTP method, path, and optional JSON body and returns
 *       a {@link WireResponse}.</li>
 * </ul>
 *
 * <h2>Contract Test Methods</h2>
 * <ul>
 *   <li>{@link #createsAndListsDispensersAccordingToContract()} — Verifies
 *       {@code POST /api/v1/dispenser} ({@code 201 Created}) and
 *       {@code GET /api/v1/dispenser} ({@code 200 OK}) wire payloads.</li>
 *   <li>{@link #updatesStatusWith204AndComputesSpendingReportWith200()} —
 *       Verifies {@code PUT /api/v1/dispenser/{id}/status} ({@code 204 No Content}
 *       with empty body) for opening and closing sessions and
 *       {@code GET /api/v1/dispenser/{id}/spending} ({@code 200 OK}) usage and
 *       cost calculation.</li>
 *   <li>{@link #translatesInvalidInputNotFoundConflictAndInternalErrorsToWireErrors()}
 *       — Verifies mapping of malformed input ({@code 400}), missing resources
 *       ({@code 404}), state conflicts ({@code 409}), and internal errors
 *       ({@code 500}) into wire error responses.</li>
 *   <li>{@link #returns404ForUnknownRoute()} — Verifies unmatched routes or
 *       methods return {@code 404 Not Found} with a wire error payload.</li>
 * </ul>
 *
 * @see InMemoryIngressFixture
 * @see WireResponse
 */
public abstract class IngressContractTest {

    /**
     * Immutable transport-neutral representation of a wire response returned by a
     * concrete ingress realization.
     *
     * @param statusCode HTTP status code returned by the realization
     * @param body       raw response body text (empty string when no body is sent)
     */
    public record WireResponse(int statusCode, String body) {
    }

    /**
     * Stateful in-memory implementation of the four inbound ports from
     * {@code festival-tap/ports}, reset before each test execution.
     */
    protected final InMemoryIngressFixture fixture = new InMemoryIngressFixture();

    /**
     * Prepares an isolated test state before each contract test runs.
     *
     * <p><strong>Actions performed:</strong> Calls {@link InMemoryIngressFixture#reset()}
     * to clear registered dispensers, session history, counters, and injected failures,
     * then delegates to {@link #resetRealization()} so the concrete transport adapter
     * is freshly wired to the clean fixture.</p>
     *
     * <p><strong>What is ensured:</strong> Every test case starts with a deterministic,
     * clean domain state and a fresh realization instance without cross-test leakage.</p>
     */
    @BeforeEach
    void setUpContractFixture() {
        fixture.reset();
        resetRealization();
    }

    /**
     * Resets or recreates the concrete transport realization wired to {@link #fixture}.
     *
     * <p><strong>Actions performed:</strong> Subclasses stop any running server or
     * re-assemble their pipeline (for example via {@code Ingress.using(...).useCases(...)})
     * using the inbound use cases exposed by {@link #fixture}.</p>
     *
     * <p><strong>What is ensured:</strong> The transport layer is active and bound to
     * the freshly reset {@link #fixture} prior to request dispatch.</p>
     */
    protected abstract void resetRealization();

    /**
     * Sends a simulated or live HTTP request to the concrete ingress realization and
     * captures the resulting {@link WireResponse}.
     *
     * <p><strong>Actions performed:</strong> Subclasses translate {@code method},
     * {@code path}, and optional {@code body} into their transport-specific request
     * representation (such as an outbound HTTP client call or an API Gateway proxy
     * event), invoke the realization, and adapt the result into a
     * {@link WireResponse}.</p>
     *
     * <p><strong>What is ensured:</strong> Contract assertions can exercise any
     * realization through a single uniform status-code and body interface.</p>
     *
     * @param method HTTP verb (e.g., {@code "GET"}, {@code "POST"}, {@code "PUT"})
     * @param path   request path including leading slash (e.g., {@code "/api/v1/dispenser"})
     * @param body   optional JSON request payload, or {@code null} when no body is sent
     * @return captured {@link WireResponse} containing HTTP status code and body
     */
    protected abstract WireResponse sendRequest(String method, String path, String body);

    /**
     * Verifies dispenser creation and collection listing against the wire contract.
     *
     * <p><strong>Actions performed:</strong> Sends {@code POST /api/v1/dispenser} with a
     * JSON payload specifying {@code "flow_volume": 0.5}, then sends
     * {@code GET /api/v1/dispenser}.</p>
     *
     * <p><strong>What is tested:</strong> Creation returns HTTP {@code 201} with the
     * generated dispenser {@code id} ({@code "tap-1"}) and {@code flow_volume}
     * ({@code 0.5}), and listing returns HTTP {@code 200} with a JSON array containing
     * that dispenser.</p>
     */
    @Test
    void createsAndListsDispensersAccordingToContract() {
        WireResponse created = sendRequest("POST", "/api/v1/dispenser", """
                {"flow_volume": 0.5}
                """);

        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body())
                .contains("\"id\":\"tap-1\"")
                .contains("\"flow_volume\":0.5");

        WireResponse listed = sendRequest("GET", "/api/v1/dispenser", null);
        assertThat(listed.statusCode()).isEqualTo(200);
        assertThat(listed.body())
                .startsWith("[")
                .endsWith("]")
                .contains("\"id\":\"tap-1\"")
                .contains("\"flow_volume\":0.5");
    }

    /**
     * Verifies dispenser status transitions and spending report calculation.
     *
     * <p><strong>Actions performed:</strong> Creates dispenser {@code tap-1} with flow
     * volume {@code 0.5}, sends {@code PUT /api/v1/dispenser/tap-1/status} with
     * {@code "open"} at {@code 2026-12-02T09:00:00Z}, sends
     * {@code PUT /api/v1/dispenser/tap-1/status} with {@code "close"} at
     * {@code 2026-12-02T09:00:10Z} (a 10-second pour session), and requests
     * {@code GET /api/v1/dispenser/tap-1/spending}.</p>
     *
     * <p><strong>What is tested:</strong> Both status updates respond with HTTP
     * {@code 204} and an empty body, and the spending report responds with HTTP
     * {@code 200}, correctly calculating the US-09 metrics: {@code volume_dispensed}
     * ({@code 5.0}), {@code total_spent} ({@code 5.0}), and {@code total_price}
     * ({@code 61.25}) based on the {@code beer_price} of {@code 12.25}.</p>
     */
    @Test
    void updatesStatusWith204AndComputesSpendingReportWith200() {
        WireResponse created = sendRequest("POST", "/api/v1/dispenser", """
                {"flow_volume": 0.5}
                """);
        assertThat(created.statusCode()).isEqualTo(201);

        WireResponse opened = sendRequest("PUT", "/api/v1/dispenser/tap-1/status", """
                {"status": "open", "updated_at": "2026-12-02T09:00:00Z"}
                """);
        assertThat(opened.statusCode()).isEqualTo(204);
        assertThat(opened.body()).isEmpty();

        WireResponse closed = sendRequest("PUT", "/api/v1/dispenser/tap-1/status", """
                {"status": "close", "updated_at": "2026-12-02T09:00:10Z"}
                """);
        assertThat(closed.statusCode()).isEqualTo(204);
        assertThat(closed.body()).isEmpty();

        WireResponse spending = sendRequest("GET", "/api/v1/dispenser/tap-1/spending", null);
        assertThat(spending.statusCode()).isEqualTo(200);

        // 10s duration * 0.5 L/s = 5.0 L volume
        // US-09: total_spent = volume (5.0)
        // US-09: total_price = spent * price (5.0 * 12.25 = 61.25)
        assertThat(spending.body())
                .contains("\"amount\":61.25")
                .contains("\"usages\":[")
                .contains("\"flow_volume\":0.5")
                .contains("\"volume_dispensed\":5.0")
                .contains("\"beer_price\":12.25")
                .contains("\"total_spent\":5.0")
                .contains("\"total_price\":61.25");
    }

    /**
     * Verifies error translation from malformed inputs and port boundary exceptions
     * into HTTP status codes and standardized wire error payloads.
     *
     * <p><strong>Actions performed:</strong> Submits malformed JSON to
     * {@code POST /api/v1/dispenser}, queries spending for a non-existent tap
     * ({@code missing-tap}), creates and opens {@code tap-1} and then sends a
     * duplicate {@code "open"} status change, and configures {@link #fixture} to throw
     * an internal {@code FestivalException} ({@code CORRUPTED_EVENT_STREAM}) on the
     * subsequent spending lookup.</p>
     *
     * <p><strong>What is tested:</strong> Malformed input maps to {@code 400} with
     * {@code INVALID_TAP_COMMAND}, missing tap maps to {@code 404} with
     * {@code TAP_NOT_FOUND}, conflicting open state maps to {@code 409} with
     * {@code TAP_ALREADY_OPEN}, and internal exceptions map to {@code 500} with
     * {@code CORRUPTED_EVENT_STREAM}, each including the matching
     * {@code statusCode} in the JSON body.</p>
     */
    @Test
    void translatesInvalidInputNotFoundConflictAndInternalErrorsToWireErrors() {
        WireResponse badJson = sendRequest("POST", "/api/v1/dispenser", "{bad-json");
        assertThat(badJson.statusCode()).isEqualTo(400);
        assertThat(badJson.body())
                .contains("\"error\":\"INVALID_TAP_COMMAND\"")
                .contains("\"statusCode\":400");

        WireResponse notFound = sendRequest("GET", "/api/v1/dispenser/missing-tap/spending", null);
        assertThat(notFound.statusCode()).isEqualTo(404);
        assertThat(notFound.body())
                .contains("\"error\":\"TAP_NOT_FOUND\"")
                .contains("\"statusCode\":404");

        sendRequest("POST", "/api/v1/dispenser", """
                {"flow_volume": 0.4}
                """);
        sendRequest("PUT", "/api/v1/dispenser/tap-1/status", """
                {"status": "open", "updated_at": "2026-12-02T09:00:00Z"}
                """);
        WireResponse conflict = sendRequest("PUT", "/api/v1/dispenser/tap-1/status", """
                {"status": "open", "updated_at": "2026-12-02T09:01:00Z"}
                """);
        assertThat(conflict.statusCode()).isEqualTo(409);
        assertThat(conflict.body())
                .contains("\"error\":\"TAP_ALREADY_OPEN\"")
                .contains("\"statusCode\":409");

        fixture.failNextWith(InMemoryIngressFixture.internalError("CORRUPTED_EVENT_STREAM", "Stream corrupt"));
        WireResponse internal = sendRequest("GET", "/api/v1/dispenser/tap-1/spending", null);
        assertThat(internal.statusCode()).isEqualTo(500);
        assertThat(internal.body())
                .contains("\"error\":\"CORRUPTED_EVENT_STREAM\"")
                .contains("\"statusCode\":500");
    }

    /**
     * Verifies handling of requests targeting an unregistered route.
     *
     * <p><strong>Actions performed:</strong> Sends {@code GET /api/v1/unknown} through
     * the ingress realization.</p>
     *
     * <p><strong>What is tested:</strong> Unmatched paths return HTTP {@code 404} with
     * {@code "statusCode":404} in the response body.</p>
     */
    @Test
    void returns404ForUnknownRoute() {
        WireResponse unknown = sendRequest("GET", "/api/v1/unknown", null);
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(unknown.body()).contains("\"statusCode\":404");
    }
}