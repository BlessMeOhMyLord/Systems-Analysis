package dev.foodready.common;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record OrderStatusChanged(
        UUID eventId, UUID orderId, UUID customerId, Status status,
        Instant occurredAt, String cancellationReason
) {
    public static final String TOPIC = "orders.status-changed.v1";

    public enum Status { READY, CANCELLED }

    public OrderStatusChanged {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (status == Status.CANCELLED
                && (cancellationReason == null || cancellationReason.isBlank() || cancellationReason.length() > 255)) {
            throw new IllegalArgumentException("CANCELLED requires a reason of up to 255 characters");
        }
        if (status == Status.READY && cancellationReason != null) {
            throw new IllegalArgumentException("READY must have a null cancellationReason");
        }
    }
}
