package dev.foodready.order;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@RestController
class NotificationGateway {
    private final RestClient notifications;

    NotificationGateway(RestClient.Builder builder, @Value("${foodready.notification-url}") String serviceUrl) {
        var httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.notifications = builder.baseUrl(serviceUrl).requestFactory(factory).build();
    }

    // Keep browser requests on the UI origin. The notification service verifies the same Basic credentials.
    @GetMapping("/api/notifications")
    JsonNode list(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        try {
            return notifications.get().uri("/api/notifications").header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Уведомления временно недоступны.", e);
        }
    }
}
