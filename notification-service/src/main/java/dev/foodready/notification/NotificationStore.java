package dev.foodready.notification;

import dev.foodready.common.OrderStatusChanged;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class NotificationStore {
    private final JdbcClient jdbc;

    NotificationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean insert(OrderStatusChanged event, String message) {
        return jdbc.sql("""
                INSERT INTO notifications (id, event_id, customer_id, order_id, message)
                VALUES (:id, :eventId, :customerId, :orderId, :message)
                ON CONFLICT (event_id) DO NOTHING
                """)
                .param("id", UUID.randomUUID()).param("eventId", event.eventId())
                .param("customerId", event.customerId()).param("orderId", event.orderId())
                .param("message", message).update() == 1;
    }

    List<NotificationView> list(UUID customerId) {
        return jdbc.sql("""
                SELECT id, event_id, order_id, message, created_at FROM notifications
                WHERE customer_id = :customerId ORDER BY created_at DESC, id DESC
                """)
                .param("customerId", customerId)
                .query((rs, row) -> new NotificationView(rs.getObject("id", UUID.class),
                        rs.getObject("event_id", UUID.class), rs.getObject("order_id", UUID.class),
                        rs.getString("message"), rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    record NotificationView(UUID id, UUID eventId, UUID orderId, String message, Instant createdAt) {}
}
