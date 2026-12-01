package dev.foodready.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import dev.foodready.common.OrderStatusChanged;
import dev.foodready.order.OrderModels.ChangeStatus;
import dev.foodready.order.OrderModels.CreateOrder;
import dev.foodready.order.OrderModels.MenuItem;
import dev.foodready.order.OrderModels.OrderItem;
import dev.foodready.order.OrderModels.OrderLine;
import dev.foodready.order.OrderStore.StoredOrder;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    private static final UUID CUSTOMER = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final UUID ORDER = UUID.randomUUID();
    private static final UUID BURGER = UUID.randomUUID();
    private static final UUID LEMONADE = UUID.randomUUID();

    @Mock OrderStore store;
    @Mock OrderOutbox outbox;

    @Test
    void createsNewOrderAndPersistsPricesFromMenu() {
        var burger = new MenuItem(BURGER, "Бургер", new BigDecimal("300.00"));
        var lemonade = new MenuItem(LEMONADE, "Лимонад", new BigDecimal("99.90"));
        when(store.availableMenuItems(List.of(BURGER, LEMONADE))).thenReturn(List.of(burger, lemonade));

        var order = new OrderService(store, outbox).create(CUSTOMER, new CreateOrder(List.of(
                new OrderLine(BURGER, 2), new OrderLine(LEMONADE, 1))));

        var items = List.of(new OrderItem(BURGER, burger.name(), 2, burger.price()),
                new OrderItem(LEMONADE, lemonade.name(), 1, lemonade.price()));
        assertThat(order.id()).isNotNull();
        assertThat(order.status()).isEqualTo(OrderStatus.NEW);
        assertThat(order.customerId()).isEqualTo(CUSTOMER);
        assertThat(order.totalAmount()).isEqualByComparingTo("699.90");
        assertThat(order.items()).containsExactlyElementsOf(items);

        var saved = ArgumentCaptor.forClass(StoredOrder.class);
        verify(store).insert(saved.capture(), eq(items));
        assertThat(saved.getValue().view(items)).isEqualTo(order);
        verifyNoInteractions(outbox);
    }

    @Test
    void refusesAnUnavailableItemBeforeWritingTheOrder() {
        when(store.availableMenuItems(List.of(BURGER))).thenReturn(List.of());

        assertThatThrownBy(() -> new OrderService(store, outbox)
                .create(CUSTOMER, new CreateOrder(List.of(new OrderLine(BURGER, 1)))))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(store).availableMenuItems(List.of(BURGER));
        verifyNoMoreInteractions(store);
        verifyNoInteractions(outbox);
    }

    @ParameterizedTest
    @CsvSource({"NEW, READY", "READY, CANCELLED", "PREPARING, PREPARING", "CANCELLED, PREPARING",
            "COMPLETED, CANCELLED"})
    void refusesInvalidTransitions(OrderStatus current, OrderStatus target) {
        var service = new OrderService(store, outbox);
        when(store.lockForEmployee(ORDER, EMPLOYEE)).thenReturn(Optional.of(order(current)));

        assertThatThrownBy(() -> service.changeStatus(ORDER, EMPLOYEE, new ChangeStatus(target, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        verify(store).lockForEmployee(ORDER, EMPLOYEE);
        verifyNoMoreInteractions(store);
        verifyNoInteractions(outbox);
    }

    @Test
    void refusesCancellationWithBlankReason() {
        var service = new OrderService(store, outbox);
        when(store.lockForEmployee(ORDER, EMPLOYEE)).thenReturn(Optional.of(order(OrderStatus.NEW)));

        assertThatThrownBy(() -> service.changeStatus(ORDER, EMPLOYEE, new ChangeStatus(OrderStatus.CANCELLED, "  ")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(store).lockForEmployee(ORDER, EMPLOYEE);
        verifyNoMoreInteractions(store);
        verifyNoInteractions(outbox);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"NEW", "PREPARING"})
    void savesCancellationReasonAndEnqueuesAnEvent(OrderStatus current) {
        var service = new OrderService(store, outbox);
        when(store.lockForEmployee(ORDER, EMPLOYEE)).thenReturn(Optional.of(order(current)));
        when(store.attachItems(any(StoredOrder.class)))
                .thenAnswer(call -> call.getArgument(0, StoredOrder.class).view(List.of()));

        var updated = service.changeStatus(ORDER, EMPLOYEE,
                new ChangeStatus(OrderStatus.CANCELLED, "  Закончились ингредиенты  "));

        assertThat(updated.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(updated.cancellationReason()).isEqualTo("Закончились ингредиенты");
        verify(store).updateStatus(order(current).withStatus(OrderStatus.CANCELLED, updated.cancellationReason()));
        var event = ArgumentCaptor.forClass(OrderStatusChanged.class);
        verify(outbox).enqueue(event.capture());
        assertThat(event.getValue().status()).isEqualTo(OrderStatusChanged.Status.CANCELLED);
        assertThat(event.getValue().customerId()).isEqualTo(CUSTOMER);
        assertThat(event.getValue().orderId()).isEqualTo(ORDER);
        assertThat(event.getValue().cancellationReason()).isEqualTo(updated.cancellationReason());
    }

    private static StoredOrder order(OrderStatus status) {
        return new StoredOrder(ORDER, CUSTOMER, status, new BigDecimal("300.00"), null, Instant.EPOCH);
    }
}
