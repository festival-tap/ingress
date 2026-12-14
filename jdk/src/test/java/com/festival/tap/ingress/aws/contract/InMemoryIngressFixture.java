package com.festival.tap.ingress.aws.contract;

import com.festival.tap.core.ports.dto.PourSessionDto;
import com.festival.tap.core.ports.dto.TapDto;
import com.festival.tap.core.ports.dto.TapUsageReportDto;
import com.festival.tap.core.ports.exception.FestivalException;
import com.festival.tap.core.ports.exception.InvalidTapCommandException;
import com.festival.tap.core.ports.exception.PortErrorCategory;
import com.festival.tap.core.ports.exception.TapConflictException;
import com.festival.tap.core.ports.exception.TapNotFoundException;
import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Deterministic in-memory fixture implementing the four inbound ports from
 * {@code festival-tap/ports} for contract testing across transport realizations.
 */
public final class InMemoryIngressFixture {

    private record TapRecord(String id, double flowVolume, boolean open, Instant openedAt, List<PourSessionDto> sessions) {
    }

    private final AtomicInteger counter = new AtomicInteger(0);
    private final Map<String, TapRecord> taps = new LinkedHashMap<>();
    private RuntimeException nextFailure;

    public void reset() {
        counter.set(0);
        taps.clear();
        nextFailure = null;
    }

    public void failNextWith(RuntimeException ex) {
        this.nextFailure = ex;
    }

    private void throwIfConfiguredFailure() {
        if (nextFailure != null) {
            RuntimeException ex = nextFailure;
            nextFailure = null;
            throw ex;
        }
    }

    public TapCreationUseCase creationUseCase() {
        return command -> {
            throwIfConfiguredFailure();
            if (command == null) {
                throw new InvalidTapCommandException("command must not be null");
            }
            String id = "tap-" + counter.incrementAndGet();
            TapRecord record = new TapRecord(id, command.flowVolume(), false, null, new ArrayList<>());
            taps.put(id, record);
            return new TapDto(record.id(), record.flowVolume());
        };
    }

    public TapListUseCase listUseCase() {
        return () -> {
            throwIfConfiguredFailure();
            return taps.values().stream()
                    .map(r -> new TapDto(r.id(), r.flowVolume()))
                    .toList();
        };
    }

    public TapEventIngressUseCase eventIngressUseCase() {
        return command -> {
            throwIfConfiguredFailure();
            if (command == null) {
                throw new InvalidTapCommandException("command must not be null");
            }
            TapRecord current = taps.get(command.tapId());
            if (current == null) {
                throw new TapNotFoundException("Tap not found: " + command.tapId());
            }

            String status = command.status();
            if ("open".equalsIgnoreCase(status)) {
                if (current.open()) {
                    throw new TapConflictException("Tap already open: " + current.id(), "TAP_ALREADY_OPEN");
                }
                taps.put(current.id(), new TapRecord(
                        current.id(),
                        current.flowVolume(),
                        true,
                        command.occurredAt(),
                        current.sessions()
                ));
            } else if ("close".equalsIgnoreCase(status)) {
                if (!current.open()) {
                    throw new TapConflictException("Tap already closed: " + current.id(), "TAP_ALREADY_CLOSED");
                }

                // US-09 Math Calculation
                double beerPrice = 12.25;
                double durationSeconds = Duration.between(current.openedAt(), command.occurredAt()).toMillis() / 1000.0;
                double volumeDispensed = durationSeconds * current.flowVolume();
                double totalSpent = volumeDispensed;
                double totalPrice = totalSpent * beerPrice;

                List<PourSessionDto> updatedSessions = new ArrayList<>(current.sessions());
                updatedSessions.add(new PourSessionDto(
                        current.id(),
                        current.flowVolume(),
                        current.openedAt(),
                        command.occurredAt(),
                        beerPrice,
                        volumeDispensed,
                        totalSpent,
                        totalPrice
                ));
                taps.put(current.id(), new TapRecord(
                        current.id(),
                        current.flowVolume(),
                        false,
                        null,
                        updatedSessions
                ));
            } else {
                throw new InvalidTapCommandException("Unsupported status: " + status);
            }
        };
    }

    public TapUsageReportFetchingUseCase usageReportUseCase() {
        return command -> {
            throwIfConfiguredFailure();
            if (command == null) {
                throw new InvalidTapCommandException("command must not be null");
            }
            TapRecord current = taps.get(command.tapId());
            if (current == null) {
                throw new TapNotFoundException("Tap not found: " + command.tapId());
            }
            Instant snapshotAt = Instant.parse("2026-12-02T10:00:00Z");
            List<PourSessionDto> allSessions = new ArrayList<>(current.sessions());
            if (current.open()) {
                // US-09 Math Calculation for open session
                double beerPrice = 12.25;
                double durationSeconds = Duration.between(current.openedAt(), snapshotAt).toMillis() / 1000.0;
                double volumeDispensed = durationSeconds * current.flowVolume();
                double totalSpent = volumeDispensed;
                double totalPrice = totalSpent * beerPrice;

                allSessions.add(new PourSessionDto(
                        current.id(),
                        current.flowVolume(),
                        current.openedAt(),
                        null,
                        beerPrice,
                        volumeDispensed,
                        totalSpent,
                        totalPrice
                ));
            }
            return new TapUsageReportDto(UUID.randomUUID(), snapshotAt, current.id(), allSessions);
        };
    }

    public static FestivalException internalError(String code, String message) {
        return new FestivalException(message, PortErrorCategory.INTERNAL_ERROR, code);
    }
}