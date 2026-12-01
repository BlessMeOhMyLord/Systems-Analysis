package dev.foodready.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class OrderModels {
    private OrderModels() {}

    record MenuItem(UUID id, String name, BigDecimal price) {}

    record CreateOrder(@NotEmpty(message = "Добавьте хотя бы одно блюдо.")
                       List<@NotNull @Valid OrderLine> items) {}

    record OrderLine(@NotNull UUID menuId,
                     @NotNull @Positive(message = "Количество должно быть больше нуля.") Integer quantity) {}

    record ChangeStatus(@NotNull OrderStatus status, @Size(max = 255) String reason) {}

    record OrderItem(UUID menuId, String name, int quantity, BigDecimal unitPrice) {}

    record OrderView(UUID id, UUID customerId, OrderStatus status, BigDecimal totalAmount,
                     String cancellationReason, Instant createdAt, List<OrderItem> items) {}
}
