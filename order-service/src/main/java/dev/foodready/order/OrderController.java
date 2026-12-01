package dev.foodready.order;

import dev.foodready.common.AccountPrincipal;
import dev.foodready.order.OrderModels.ChangeStatus;
import dev.foodready.order.OrderModels.CreateOrder;
import dev.foodready.order.OrderModels.MenuItem;
import dev.foodready.order.OrderModels.OrderView;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class OrderController {
    private final OrderStore store;
    private final OrderService service;

    OrderController(OrderStore store, OrderService service) {
        this.store = store;
        this.service = service;
    }

    @GetMapping("/api/me")
    Profile me(@AuthenticationPrincipal AccountPrincipal user) {
        return new Profile(user.getUsername(), user.isEmployee() ? "EMPLOYEE" : "CUSTOMER");
    }

    @GetMapping("/api/menu")
    List<MenuItem> menu() {
        return store.menu();
    }

    @GetMapping("/api/orders")
    List<OrderView> list(@AuthenticationPrincipal AccountPrincipal user) {
        return user.isEmployee() ? store.listForEmployee(user.id()) : store.listForCustomer(user.id());
    }

    @GetMapping("/api/orders/{id}")
    OrderView details(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        var order = user.isEmployee() ? store.findForEmployee(id, user.id()) : store.findForCustomer(id, user.id());
        return order.orElseThrow(OrderService::notFound);
    }

    @PostMapping(path = "/api/orders", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OrderView> create(@AuthenticationPrincipal AccountPrincipal user, @Valid @RequestBody CreateOrder request) {
        OrderView order = service.create(user.id(), request);
        return ResponseEntity.created(URI.create("/api/orders/" + order.id())).body(order);
    }

    @PatchMapping(path = "/api/orders/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    OrderView changeStatus(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
                           @Valid @RequestBody ChangeStatus request) {
        return service.changeStatus(id, user.id(), request);
    }

    record Profile(String login, String role) {}
}
