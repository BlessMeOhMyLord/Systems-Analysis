package dev.foodready.notification;

import dev.foodready.common.AccountPrincipal;
import dev.foodready.notification.NotificationStore.NotificationView;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NotificationController {
    private final NotificationStore store;

    NotificationController(NotificationStore store) {
        this.store = store;
    }

    @GetMapping("/api/notifications")
    List<NotificationView> list(@AuthenticationPrincipal AccountPrincipal user) {
        return store.list(user.id());
    }
}
