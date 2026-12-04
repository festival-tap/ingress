package com.festival.tap.ingress.http;

import com.festival.tap.core.ports.dto.PourSessionDto;
import com.festival.tap.core.ports.dto.TapDto;
import com.festival.tap.core.ports.dto.TapUsageReportDto;
import com.festival.tap.core.ports.exception.FestivalException;
import com.festival.tap.core.ports.exception.PortErrorCategory;
import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;
import com.festival.tap.core.ports.in.command.CreateTapCommand;
import com.festival.tap.core.ports.in.command.FetchUsageReportCommand;
import com.festival.tap.core.ports.in.command.TapEventCommand;
import com.festivaltap.contract.dto.ApiCreateDispenserRequest;
import com.festivaltap.contract.dto.ApiDispenser;
import com.festivaltap.contract.dto.ApiErrorResponse;
import com.festivaltap.contract.dto.ApiSpendingResponse;
import com.festivaltap.contract.dto.ApiStatusChangeRequest;
import com.festivaltap.contract.dto.ApiUsageLine;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Transport-neutral HTTP dispatcher translating {@code /api/v1/dispenser} requests into
 * {@code festival-tap/ports} commands and mapping boundary DTOs and {@link FestivalException}
 * failures into {@code com.festivaltap.contract.dto} wire responses.
 *
 * <p><strong>Essence:</strong> Acts as the core translation boundary of
 * {@code festival-tap/ingress}—bridging external HTTP/JSON wire contracts
 * ({@code festival-tap/api-contract}) with inner Java use cases and boundary DTOs
 * ({@code festival-tap/ports}) without framework coupling or domain leakage.</p>
 *
 * <h2>API-Contract &amp; Ports Mapping</h2>
 * <p>Because {@code festival-tap/ports} models transport-neutral commands, boundary DTOs, and
 * error categories while {@code festival-tap/api-contract} defines external JSON schemas and HTTP
 * status codes, mapping is asymmetric and domain-guided rather than a raw 1-to-1 copy:</p>
 * <ul>
 *   <li><strong>Create Dispenser ({@code POST /api/v1/dispenser}):</strong> Parses
 *       {@link ApiCreateDispenserRequest} and maps {@code flow_volume} to
 *       {@link CreateTapCommand}, returning HTTP {@code 201} with {@link ApiDispenser} projected
 *       from {@link TapDto} (with unmodeled wire fields such as status, timestamps, and spend
 *       set to {@code null}).</li>
 *   <li><strong>List Dispensers ({@code GET /api/v1/dispenser}):</strong> Queries
 *       {@link TapListUseCase#findAll()} and projects each {@link TapDto} into an
 *       {@link ApiDispenser} JSON array with HTTP {@code 200}.</li>
 *   <li><strong>Change Status ({@code PUT /api/v1/dispenser/{id}/status}):</strong> Parses
 *       {@link ApiStatusChangeRequest}, extracts {@code {id}} from the URL path, converts
 *       {@code updated_at} to {@link Instant}, generates a UUID {@code eventId}, invokes
 *       {@link TapEventIngressUseCase#registerTapState(TapEventCommand)}, and returns HTTP
 *       {@code 204} with no body.</li>
 *   <li><strong>Fetch Spending ({@code GET /api/v1/dispenser/{id}/spending}):</strong> Wraps
 *       {@code {id}} in {@link FetchUsageReportCommand}, reads {@link TapUsageReportDto} and its
 *       {@link PourSessionDto} entries, computes per-session spend from elapsed seconds
 *       (using {@code closedAt} or {@code snapshotAt} for open sessions), {@code tapFlowVolume},
 *       and {@code beerPrice}, maps each session to an {@link ApiUsageLine} with UTC
 *       {@link OffsetDateTime} bounds, sums line spend into {@link ApiSpendingResponse#amount()},
 *       and returns HTTP {@code 200}.</li>
 *   <li><strong>Errors ({@link FestivalException} &amp; Parse/Routing Errors):</strong> Maps
 *       {@link PortErrorCategory} to HTTP status codes ({@code INVALID_INPUT} &rarr; {@code 400},
 *       {@code NOT_FOUND} &rarr; {@code 404}, {@code CONFLICT} &rarr; {@code 409},
 *       {@code INTERNAL_ERROR} &rarr; {@code 500}), maps {@link IllegalArgumentException} and
 *       {@link java.time.format.DateTimeParseException} to {@code 400}
 *       ({@code "INVALID_TAP_COMMAND"}), maps unmatched routes to {@code 404}
 *       ({@code "NOT_FOUND"}), and serializes {@link ApiErrorResponse}.</li>
 * </ul>
 *
 * <h2>Public Types &amp; Methods</h2>
 * <ul>
 *   <li>{@link TapHttpDispatcher#TapHttpDispatcher(TapCreationUseCase, TapListUseCase, TapEventIngressUseCase, TapUsageReportFetchingUseCase)}
 *       — Constructs the dispatcher from the four inbound use cases.</li>
 *   <li>{@link TapHttpDispatcher#dispatch(HttpRequest)} — Routes and executes an inbound
 *       {@link HttpRequest}, returning a {@link HttpResponse}.</li>
 *   <li>{@link HttpRequest} — Immutable wire request holder carrying HTTP method, path, and
 *       raw body.</li>
 *   <li>{@link HttpResponse} — Immutable wire response holder with
 *       {@link HttpResponse#json(int, String)} and {@link HttpResponse#noContent()}
 *       factories.</li>
 * </ul>
 *
 * <h2>Usage Examples</h2>
 * <pre>{@code
 * TapHttpDispatcher dispatcher = new TapHttpDispatcher(
 *         createTapUseCase,
 *         listTapsUseCase,
 *         tapEventUseCase,
 *         usageReportUseCase
 * );
 *
 * // 1. Create a dispenser
 * TapHttpDispatcher.HttpResponse created = dispatcher.dispatch(
 *         new TapHttpDispatcher.HttpRequest(
 *                 "POST",
 *                 "/api/v1/dispenser",
 *                 "{\"flow_volume\":0.5}"
 *         )
 * );
 *
 * // 2. Transition tap state to open (returns 204 No Content)
 * TapHttpDispatcher.HttpResponse opened = dispatcher.dispatch(
 *         new TapHttpDispatcher.HttpRequest(
 *                 "PUT",
 *                 "/api/v1/dispenser/tap-1/status",
 *                 "{\"status\":\"open\",\"updated_at\":\"2026-12-02T09:00:00Z\"}"
 *         )
 * );
 *
 * // 3. Fetch spending summary
 * TapHttpDispatcher.HttpResponse spending = dispatcher.dispatch(
 *         new TapHttpDispatcher.HttpRequest(
 *                 "GET",
 *                 "/api/v1/dispenser/tap-1/spending",
 *                 null
 *         )
 * );
 * }</pre>
 *
 * @see JsonCodec
 * @see CreateTapCommand
 * @see TapEventCommand
 * @see FetchUsageReportCommand
 * @see TapDto
 * @see TapUsageReportDto
 * @see PourSessionDto
 * @see FestivalException
 */
public final class TapHttpDispatcher {

    /**
     * Immutable transport-neutral HTTP request passed to {@link #dispatch(HttpRequest)}.
     *
     * @param method HTTP verb such as {@code "GET"}, {@code "POST"}, or {@code "PUT"}
     * @param path   request path, optionally including a query string
     * @param body   raw JSON payload or {@code null} when no body is supplied
     */
    public record HttpRequest(String method, String path, String body) {
    }

    /**
     * Immutable transport-neutral HTTP response returned by {@link #dispatch(HttpRequest)}.
     *
     * @param statusCode  HTTP status code
     * @param contentType response media type (such as {@code "application/json"}), or {@code null}
     * @param body        serialized response body (empty string for bodyless responses)
     */
    public record HttpResponse(int statusCode, String contentType, String body) {

        /**
         * Creates a JSON response with {@code Content-Type: application/json}.
         *
         * @param statusCode HTTP status code
         * @param jsonBody   serialized JSON payload
         * @return configured {@link HttpResponse}
         */
        public static HttpResponse json(int statusCode, String jsonBody) {
            return new HttpResponse(statusCode, "application/json", jsonBody);
        }

        /**
         * Creates an HTTP {@code 204 No Content} response with an empty body.
         *
         * @return {@code 204} {@link HttpResponse}
         */
        public static HttpResponse noContent() {
            return new HttpResponse(204, null, "");
        }
    }

    private final TapCreationUseCase createTapUseCase;
    private final TapListUseCase listTapsUseCase;
    private final TapEventIngressUseCase tapEventUseCase;
    private final TapUsageReportFetchingUseCase usageReportUseCase;

    /**
     * Creates a {@link TapHttpDispatcher} bound to the inbound use cases of
     * {@code festival-tap/ports}.
     *
     * @param createTapUseCase   use case for registering new tap dispensers; never {@code null}
     * @param listTapsUseCase     use case for listing registered tap dispensers; never {@code null}
     * @param tapEventUseCase    use case for recording tap lifecycle state changes; never {@code null}
     * @param usageReportUseCase use case for fetching tap usage and session reports; never {@code null}
     */
    public TapHttpDispatcher(
            TapCreationUseCase createTapUseCase,
            TapListUseCase listTapsUseCase,
            TapEventIngressUseCase tapEventUseCase,
            TapUsageReportFetchingUseCase usageReportUseCase) {
        this.createTapUseCase = Objects.requireNonNull(createTapUseCase, "createTapUseCase must not be null");
        this.listTapsUseCase = Objects.requireNonNull(listTapsUseCase, "listTapsUseCase must not be null");
        this.tapEventUseCase = Objects.requireNonNull(tapEventUseCase, "tapEventUseCase must not be null");
        this.usageReportUseCase = Objects.requireNonNull(usageReportUseCase, "usageReportUseCase must not be null");
    }

    /**
     * Dispatches an incoming {@link HttpRequest} to the matching {@code /api/v1/dispenser}
     * operation, translates wire payloads and port results, and maps exceptions into wire error
     * responses.
     *
     * @param request inbound HTTP request; must not be {@code null}
     * @return resulting {@link HttpResponse} with HTTP status, content type, and serialized body
     */
    public HttpResponse dispatch(HttpRequest request) {
        String method = request.method() == null ? "" : request.method().toUpperCase();
        String rawPath = stripQuery(request.path());

        try {
            if ("POST".equals(method) && "/api/v1/dispenser".equals(rawPath)) {
                ApiCreateDispenserRequest wireReq = JsonCodec.parseCreateRequest(request.body());
                TapDto created = createTapUseCase.create(new CreateTapCommand(wireReq.flowVolume()));
                return HttpResponse.json(201, JsonCodec.toJson(toApiDispenser(created)));
            }

            if ("GET".equals(method) && "/api/v1/dispenser".equals(rawPath)) {
                List<ApiDispenser> dispensers = listTapsUseCase.findAll().stream()
                        .map(TapHttpDispatcher::toApiDispenser)
                        .toList();
                return HttpResponse.json(200, JsonCodec.toJsonArray(dispensers));
            }

            String statusId = matchPathVariable(rawPath, "/api/v1/dispenser/", "/status");
            if ("PUT".equals(method) && statusId != null) {
                ApiStatusChangeRequest wireReq = JsonCodec.parseStatusChangeRequest(request.body());
                Instant occurredAt = wireReq.updatedAt().toInstant();
                tapEventUseCase.registerTapState(
                        new TapEventCommand(UUID.randomUUID().toString(), statusId, wireReq.status(), occurredAt));
                return HttpResponse.noContent();
            }

            String spendingId = matchPathVariable(rawPath, "/api/v1/dispenser/", "/spending");
            if ("GET".equals(method) && spendingId != null) {
                TapUsageReportDto report = usageReportUseCase.fetchReportFor(new FetchUsageReportCommand(spendingId));
                return HttpResponse.json(200, JsonCodec.toJson(toApiSpendingResponse(report)));
            }

            return errorResponse(404, "NOT_FOUND", "No route matches " + method + " " + rawPath);
        } catch (FestivalException ex) {
            int httpStatus = mapErrorCategory(ex.category());
            return errorResponse(httpStatus, ex.errorCode(), ex.getMessage());
        } catch (IllegalArgumentException | java.time.format.DateTimeParseException ex) {
            return errorResponse(400, "INVALID_TAP_COMMAND", ex.getMessage());
        } catch (Exception ex) {
            return errorResponse(500, "INTERNAL_ERROR", ex.getMessage());
        }
    }

    private static ApiDispenser toApiDispenser(TapDto dto) {
        return new ApiDispenser(
                dto.id(),
                dto.flowVolume(),
                null,
                null,
                null,
                null
        );
    }

    private static ApiSpendingResponse toApiSpendingResponse(TapUsageReportDto report) {
        List<PourSessionDto> sessions = report.pourSessionList() == null ? List.of() : report.pourSessionList();
        Instant snapshotAt = report.snapshotAt() == null ? Instant.now() : report.snapshotAt();
        double totalAmount = 0.0;

        List<ApiUsageLine> lines = sessions.stream()
                .map(s -> {
                    Instant opened = s.openedAt();
                    Instant closed = s.closedAt();
                    Instant effectiveEnd = closed != null ? closed : snapshotAt;
                    long seconds = (opened != null && effectiveEnd.isAfter(opened))
                            ? Duration.between(opened, effectiveEnd).getSeconds()
                            : 0L;
                    double sessionSpent = seconds * s.tapFlowVolume() * s.beerPrice();
                    OffsetDateTime openedAt = opened == null ? null : opened.atOffset(ZoneOffset.UTC);
                    OffsetDateTime closedAt = closed == null ? null : closed.atOffset(ZoneOffset.UTC);
                    return new ApiUsageLine(openedAt, closedAt, s.tapFlowVolume(), sessionSpent);
                })
                .toList();

        for (ApiUsageLine line : lines) {
            if (line.totalSpent() != null) {
                totalAmount += line.totalSpent();
            }
        }
        return new ApiSpendingResponse(totalAmount, lines);
    }

    private static HttpResponse errorResponse(int statusCode, String error, String message) {
        ApiErrorResponse body = new ApiErrorResponse(
                error,
                message,
                statusCode,
                OffsetDateTime.now(ZoneOffset.UTC)
        );
        return HttpResponse.json(statusCode, JsonCodec.toJson(body));
    }

    private static int mapErrorCategory(PortErrorCategory category) {
        if (category == null) {
            return 500;
        }
        return switch (category) {
            case INVALID_INPUT -> 400;
            case NOT_FOUND -> 404;
            case CONFLICT -> 409;
            case INTERNAL_ERROR -> 500;
        };
    }

    private static String stripQuery(String path) {
        if (path == null) {
            return "";
        }
        int qIdx = path.indexOf('?');
        return qIdx >= 0 ? path.substring(0, qIdx) : path;
    }

    private static String matchPathVariable(String path, String prefix, String suffix) {
        if (!path.startsWith(prefix) || !path.endsWith(suffix)) {
            return null;
        }
        int start = prefix.length();
        int end = path.length() - suffix.length();
        if (end <= start) {
            return null;
        }
        String segment = path.substring(start, end);
        if (segment.contains("/")) {
            return null;
        }
        String decoded = URLDecoder.decode(segment, StandardCharsets.UTF_8);
        return decoded.isBlank() ? null : decoded;
    }
}