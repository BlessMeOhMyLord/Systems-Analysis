package dev.foodready.order;

import dev.foodready.order.OrderModels.MenuItem;
import dev.foodready.order.OrderModels.OrderItem;
import dev.foodready.order.OrderModels.OrderView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class OrderStore {
    private static final UUID CAFE_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final String ORDER_COLUMNS = "id, customer_id, status, total_amount, cancellation_reason, created_at";
    private static final RowMapper<StoredOrder> ORDER_ROW = (rs, row) -> new StoredOrder(
            rs.getObject("id", UUID.class), rs.getObject("customer_id", UUID.class),
            OrderStatus.valueOf(rs.getString("status")), rs.getBigDecimal("total_amount"),
            rs.getString("cancellation_reason"), rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    OrderStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<MenuItem> menu() {
        return jdbc.sql("SELECT id, name, price FROM menu WHERE is_available ORDER BY id")
                .query(MenuItem.class).list();
    }

    List<MenuItem> availableMenuItems(List<UUID> ids) {
        return jdbc.sql("SELECT id, name, price FROM menu WHERE is_available AND id IN (:ids)")
                .param("ids", ids).query(MenuItem.class).list();
    }

    void insert(StoredOrder order, List<OrderItem> items) {
        jdbc.sql("""
                INSERT INTO orders (id, customer_id, cafe_id, status, total_amount, created_at)
                VALUES (:id, :customer, :cafe, 'NEW', :total, :createdAt)
                """)
                .param("id", order.id()).param("customer", order.customerId()).param("cafe", CAFE_ID)
                .param("total", order.totalAmount()).param("createdAt", order.createdAt().atOffset(ZoneOffset.UTC))
                .update();
        for (OrderItem item : items) {
            jdbc.sql("""
                    INSERT INTO order_items (id, order_id, menu_id, quantity, unit_price)
                    VALUES (:id, :orderId, :menuId, :quantity, :unitPrice)
                    """)
                    .param("id", UUID.randomUUID()).param("orderId", order.id()).param("menuId", item.menuId())
                    .param("quantity", item.quantity()).param("unitPrice", item.unitPrice()).update();
        }
    }

    List<OrderView> listForCustomer(UUID customerId) {
        return attachItems(jdbc.sql("SELECT " + ORDER_COLUMNS + " FROM orders WHERE customer_id = :customer"
                        + " ORDER BY created_at DESC, id DESC")
                .param("customer", customerId).query(ORDER_ROW).list());
    }

    List<OrderView> listForEmployee(UUID employeeId) {
        return attachItems(jdbc.sql("SELECT " + ORDER_COLUMNS + " FROM orders o"
                        + " WHERE " + employeeCafeCheck() + " ORDER BY created_at DESC, id DESC")
                .param("employee", employeeId).query(ORDER_ROW).list());
    }

    Optional<OrderView> findForCustomer(UUID id, UUID customerId) {
        return jdbc.sql("SELECT " + ORDER_COLUMNS + " FROM orders WHERE id = :id AND customer_id = :customer")
                .param("id", id).param("customer", customerId).query(ORDER_ROW).optional()
                .map(this::attachItems);
    }

    Optional<OrderView> findForEmployee(UUID id, UUID employeeId) {
        return findAssigned(id, employeeId, false).map(this::attachItems);
    }

    Optional<StoredOrder> lockForEmployee(UUID id, UUID employeeId) {
        return findAssigned(id, employeeId, true);
    }

    void updateStatus(StoredOrder order) {
        jdbc.sql("UPDATE orders SET status = :status, cancellation_reason = :reason WHERE id = :id")
                .param("status", order.status().name()).param("reason", order.cancellationReason())
                .param("id", order.id()).update();
    }

    OrderView attachItems(StoredOrder order) {
        return attachItems(List.of(order)).getFirst();
    }

    private Optional<StoredOrder> findAssigned(UUID id, UUID employeeId, boolean lock) {
        return jdbc.sql("SELECT " + ORDER_COLUMNS + " FROM orders o WHERE id = :id AND " + employeeCafeCheck()
                        + (lock ? " FOR UPDATE" : ""))
                .param("id", id).param("employee", employeeId).query(ORDER_ROW).optional();
    }

    private static String employeeCafeCheck() {
        return "EXISTS (SELECT 1 FROM cafes_cookers c WHERE c.cafe_id = o.cafe_id AND c.user_id = :employee)";
    }

    private List<OrderView> attachItems(List<StoredOrder> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = orders.stream().map(StoredOrder::id).toList();
        Map<UUID, List<OrderItem>> items = jdbc.sql("""
                SELECT oi.order_id, oi.menu_id, m.name, oi.quantity, oi.unit_price
                FROM order_items oi JOIN menu m ON m.id = oi.menu_id
                WHERE oi.order_id IN (:ids)
                ORDER BY m.name, oi.menu_id
                """)
                .param("ids", ids).query(rs -> {
                    Map<UUID, List<OrderItem>> byOrder = new HashMap<>();
                    while (rs.next()) {
                        UUID orderId = rs.getObject("order_id", UUID.class);
                        byOrder.computeIfAbsent(orderId, ignored -> new ArrayList<>()).add(new OrderItem(
                                rs.getObject("menu_id", UUID.class), rs.getString("name"),
                                rs.getInt("quantity"), rs.getBigDecimal("unit_price")));
                    }
                    return byOrder;
                });
        return orders.stream().map(order -> order.view(items.getOrDefault(order.id(), List.of()))).toList();
    }

    record StoredOrder(UUID id, UUID customerId, OrderStatus status, BigDecimal totalAmount,
                       String cancellationReason, Instant createdAt) {
        StoredOrder withStatus(OrderStatus target, String reason) {
            return new StoredOrder(id, customerId, target, totalAmount, reason, createdAt);
        }

        OrderView view(List<OrderItem> items) {
            return new OrderView(id, customerId, status, totalAmount, cancellationReason, createdAt, items);
        }
    }
}
