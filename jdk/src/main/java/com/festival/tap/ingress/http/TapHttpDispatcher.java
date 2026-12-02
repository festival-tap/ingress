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
 * Transport-neutral HTTP/REST dispatcher translating {@code /api/v1/dispenser} requests
 * into inbound port commands and mapping boundary DTOs and {@link FestivalException}
 * categories into {@code com.festivaltap.contract.dto} wire responses.
 */
public final class TapHttpDispatcher {

    public record HttpRequest(String method, String path, String body) {
    }

    public record HttpResponse(int statusCode, String contentType, String body) {

        public static HttpResponse json(int statusCode, String jsonBody) {
            return new HttpResponse(statusCode, "application/json", jsonBody);
        }

        public static HttpResponse noContent() {
            return new HttpResponse(204, null, "");
        }
    }

    private final TapCreationUseCase createTapUseCase;
    private final TapListUseCase listTapsUseCase;
    private final TapEventIngressUseCase tapEventUseCase;
    private final TapUsageReportFetchingUseCase usageReportUseCase;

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
