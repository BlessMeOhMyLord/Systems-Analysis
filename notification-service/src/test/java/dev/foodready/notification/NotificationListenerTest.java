package dev.foodready.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import dev.foodready.common.OrderStatusChanged;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationListenerTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

    @Mock NotificationStore store;
    private NotificationListener listener;

    @BeforeEach
    void setUp() {
        listener = new NotificationListener(json, store, metrics);
    }

    @Test
    void savesCancellationNotificationWithReasonAndEventIds() throws Exception {
        var event = event(OrderStatusChanged.Status.CANCELLED, "Закончились ингредиенты");
        var message = "Заказ отменён. Причина: Закончились ингредиенты";
        when(store.insert(event, message)).thenReturn(true);

        listener.consume(json.writeValueAsString(event));

        verify(store).insert(event, message);
        assertThat(metrics.counter("foodready.notifications.persisted").count()).isEqualTo(1);
    }

    @Test
    void countsOnlyTheNotificationThatWasInsertedForARedeliveredEvent() throws Exception {
        var event = event(OrderStatusChanged.Status.READY, null);
        var message = "Заказ готов — его можно забрать в кафе.";
        when(store.insert(event, message)).thenReturn(true, false);
        var payload = json.writeValueAsString(event);

        listener.consume(payload);
        listener.consume(payload);

        verify(store, times(2)).insert(event, message);
        assertThat(metrics.counter("foodready.notifications.persisted").count()).isEqualTo(1);
    }

    @Test
    void discardsMalformedEventsWithoutWritingNotifications() {
        assertThatThrownBy(() -> listener.consume("{\"status\":\"READY\"}"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(store);
    }

    private static OrderStatusChanged event(OrderStatusChanged.Status status, String reason) {
        return new OrderStatusChanged(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                status, Instant.parse("2025-01-01T10:00:00Z"), reason);
    }
}
