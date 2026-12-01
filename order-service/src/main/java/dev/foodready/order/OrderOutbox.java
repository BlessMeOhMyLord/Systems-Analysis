package dev.foodready.order;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.foodready.common.OrderStatusChanged;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class OrderOutbox {
    private static final Logger log = LoggerFactory.getLogger(OrderOutbox.class);
    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final KafkaTemplate<String, String> kafka;
    private final Counter published;

    OrderOutbox(JdbcClient jdbc, ObjectMapper json, KafkaTemplate<String, String> kafka, MeterRegistry metrics) {
        this.jdbc = jdbc;
        this.json = json;
        this.kafka = kafka;
        this.published = metrics.counter("foodready.order.events.published");
    }

    void enqueue(OrderStatusChanged event) {
        try {
            jdbc.sql("""
                    INSERT INTO order_outbox (event_id, order_id, payload, created_at)
                    VALUES (:id, :orderId, :payload, :createdAt)
                    """)
                    .param("id", event.eventId()).param("orderId", event.orderId())
                    .param("payload", json.writeValueAsString(event))
                    .param("createdAt", event.occurredAt().atOffset(ZoneOffset.UTC))
                    .update();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize order event", e);
        }
    }

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void publishNext() {
        var pending = jdbc.sql("""
                SELECT event_id, order_id, payload
                FROM order_outbox WHERE published_at IS NULL
                ORDER BY created_at, event_id
                LIMIT 1 FOR UPDATE SKIP LOCKED
                """)
                .query((rs, row) -> new PendingEvent(
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("order_id", UUID.class),
                        rs.getString("payload")))
                .optional();
        if (pending.isEmpty()) {
            return;
        }

        PendingEvent event = pending.get();
        try {
            kafka.send(OrderStatusChanged.TOPIC, event.orderId().toString(), event.payload())
                    .get(10, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            log.warn("Kafka send failed; eventId={} retained for retry ({})", event.id(), e.toString());
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }

        jdbc.sql("UPDATE order_outbox SET published_at = CURRENT_TIMESTAMP WHERE event_id = :id")
                .param("id", event.id()).update();
        published.increment();
        log.info("Published order event eventId={} orderId={}", event.id(), event.orderId());
    }

    private record PendingEvent(UUID id, UUID orderId, String payload) {}
}
