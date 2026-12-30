package com.mediway.backend.notifications;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediway.backend.identity.Account.Role;
import java.util.List;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class HttpGoNotificationClient implements NotificationClient {
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final ObjectMapper json;
    private final HttpClient http;

    @Value("${app.notifications.base-url:http://127.0.0.1:8090}")
    private String baseUrl = "http://127.0.0.1:8090";

    @Value("${app.notifications.internal-secret:}")
    private String internalSecret;

    public HttpGoNotificationClient(ObjectMapper json) {
        this.json = json;
        this.http = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .build();
    }

    @Override
    public List<AppointmentUpdate> recentUpdates(Role role, long profileId) {
        String path = "/recent?role=" + role.name() + "&profileId=" + profileId;
        return List.of(get(path, AppointmentUpdate[].class));
    }

    private <T> T get(String path, Class<T> resultType) {
        try {
            var response = http.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Notification service unavailable");
            }
            T result = json.readValue(response.body(), resultType);
            if (result == null) {
                throw new IllegalStateException("Empty notification response");
            }
            return result;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted reading notifications", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Notification service unavailable", ex);
        }
    }

    @Override
    public QueueStats queueStats() {
        var body = get("/stats", com.fasterxml.jackson.databind.JsonNode.class);
        long queued = body.path("queued").asLong(-1);
        long stalled = body.path("stalled").asLong(-1);
        long oldest = body.path("oldestQueuedSeconds").asLong(-1);
        long threshold = body.path("stallThresholdSeconds").asLong(-1);
        if (stalled < 0 || queued < stalled || oldest < 0 || threshold <= 0) {
            throw new IllegalStateException("Invalid notification stats");
        }
        return new QueueStats(queued, stalled, oldest, threshold);
    }

    @Override
    public Delivery dispatch(NotificationContract contract) {
        try {
            HttpRequest request = request("")
                    .header("Content-Type", "application/json")
                    .header("X-Correlation-Id", contract.correlationId())
                    .header("Idempotency-Key", contract.eventId())
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(contract)))
                    .build();
            return send(request, contract.eventId(), true);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot serialize notification", ex);
        }
    }

    @Override
    public Delivery checkDelivery(String eventId) {
        return send(request("/" + eventId).GET().build(), eventId, false);
    }

    private HttpRequest.Builder request(String suffix) {
        if (internalSecret == null || internalSecret.isBlank()) {
            throw new IllegalStateException("NOTIFICATIONS_INTERNAL_SECRET is required for dispatch");
        }
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return HttpRequest.newBuilder(URI.create(base + "/internal/v1/notifications" + suffix))
                .timeout(TIMEOUT)
                .header("X-Internal-Secret", internalSecret);
    }

    private Delivery send(HttpRequest request, String eventId, boolean submitting) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 && response.statusCode() != 202) {
                throw new IllegalStateException("Notification service returned HTTP " + response.statusCode());
            }
            var body = json.readTree(response.body());
            if (body == null || !eventId.equals(body.path("eventId").asText())
                    || (submitting && !body.path("accepted").asBoolean())) {
                throw new IllegalStateException("Invalid notification acknowledgement");
            }
            return switch (body.path("status").asText()) {
                case "QUEUED" -> Delivery.QUEUED;
                case "DELIVERED" -> Delivery.DELIVERED;
                case "FAILED" -> throw new IllegalStateException("Notification delivery failed");
                default -> throw new IllegalStateException("Unknown notification status");
            };
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted dispatching notification", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed communicating with notification service: " + ex.getMessage(), ex);
        }
    }
}
