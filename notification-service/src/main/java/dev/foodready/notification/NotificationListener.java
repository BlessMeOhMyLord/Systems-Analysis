package dev.foodready.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.foodready.common.OrderStatusChanged;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
class NotificationListener {
    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);
    private final ObjectMapper json;
    private final NotificationStore store;
    private final Counter persisted;

    NotificationListener(ObjectMapper json, NotificationStore store, MeterRegistry metrics) {
        this.json = json;
        this.store = store;
        this.persisted = metrics.counter("foodready.notifications.persisted");
    }

    @KafkaListener(topics = OrderStatusChanged.TOPIC)
    public void consume(String payload) {
        OrderStatusChanged event = decode(payload);
        String message = switch (event.status()) {
            case READY -> "Заказ готов — его можно забрать в кафе.";
            case CANCELLED -> "Заказ отменён. Причина: " + event.cancellationReason();
        };
        if (store.insert(event, message)) {
            persisted.increment();
            log.info("Saved notification eventId={} orderId={} status={}", event.eventId(), event.orderId(), event.status());
        } else {
            log.info("Ignored duplicate order event eventId={}", event.eventId());
        }
    }

    private OrderStatusChanged decode(String payload) {
        if (payload == null) {
            throw new IllegalArgumentException("Missing order event");
        }
        try {
            OrderStatusChanged event = json.readValue(payload, OrderStatusChanged.class);
            if (event == null) {
                throw new IllegalArgumentException("Empty order event");
            }
            return event;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid order event", e);
        }
    }
}
