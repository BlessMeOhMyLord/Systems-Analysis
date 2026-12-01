package dev.foodready.order;

import dev.foodready.common.OrderStatusChanged;
import dev.foodready.order.OrderModels.ChangeStatus;
import dev.foodready.order.OrderModels.CreateOrder;
import dev.foodready.order.OrderModels.MenuItem;
import dev.foodready.order.OrderModels.OrderItem;
import dev.foodready.order.OrderModels.OrderLine;
import dev.foodready.order.OrderModels.OrderView;
import dev.foodready.order.OrderStore.StoredOrder;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final BigDecimal MAX_TOTAL = new BigDecimal("99999999.99");
    private final OrderStore store;
    private final OrderOutbox outbox;

    OrderService(OrderStore store, OrderOutbox outbox) {
        this.store = store;
        this.outbox = outbox;
    }

    @Transactional
    public OrderView create(UUID customerId, CreateOrder request) {
        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        for (OrderLine line : request.items()) {
            if (quantities.putIfAbsent(line.menuId(), line.quantity()) != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Блюдо указано в заказе дважды.");
            }
        }

        Map<UUID, MenuItem> menu = store.availableMenuItems(List.copyOf(quantities.keySet())).stream()
                .collect(Collectors.toMap(MenuItem::id, Function.identity()));
        List<OrderItem> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (var entry : quantities.entrySet()) {
            MenuItem meal = menu.get(entry.getKey());
            if (meal == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Одно из выбранных блюд недоступно.");
            }
            int quantity = entry.getValue();
            total = total.add(meal.price().multiply(BigDecimal.valueOf(quantity)));
            items.add(new OrderItem(meal.id(), meal.name(), quantity, meal.price()));
        }
        if (total.compareTo(MAX_TOTAL) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Сумма заказа слишком велика.");
        }

        StoredOrder order = new StoredOrder(UUID.randomUUID(), customerId, OrderStatus.NEW,
                total, null, Instant.now().truncatedTo(ChronoUnit.MICROS));
        store.insert(order, items);
        log.info("Created order id={} status={}", order.id(), order.status());
        return order.view(items);
    }

    @Transactional
    public OrderView changeStatus(UUID orderId, UUID employeeId, ChangeStatus request) {
        StoredOrder order = store.lockForEmployee(orderId, employeeId).orElseThrow(OrderService::notFound);
        OrderStatus target = request.status();
        if (!order.status().canMoveTo(target)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Переход из %s в %s недопустим.".formatted(order.status(), target));
        }

        String reason = null;
        if (target == OrderStatus.CANCELLED) {
            if (request.reason() == null || request.reason().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите причину отмены.");
            }
            reason = request.reason().strip();
        } else if (request.reason() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Причина применяется только при отмене.");
        }

        StoredOrder updated = order.withStatus(target, reason);
        store.updateStatus(updated);
        if (target == OrderStatus.READY || target == OrderStatus.CANCELLED) {
            outbox.enqueue(new OrderStatusChanged(UUID.randomUUID(), orderId, order.customerId(),
                    OrderStatusChanged.Status.valueOf(target.name()), Instant.now(), reason));
        }
        log.info("Changed order id={} from={} to={}", orderId, order.status(), target);
        return store.attachItems(updated);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Заказ не найден.");
    }
}
