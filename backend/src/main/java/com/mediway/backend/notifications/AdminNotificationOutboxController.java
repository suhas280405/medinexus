package com.mediway.backend.notifications;

import com.mediway.backend.notifications.OutboxDispatcherService.DispatchReport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/admin/notifications", "/api/v1/admin/notifications"})
@PreAuthorize("hasRole('ADMIN')")
public class AdminNotificationOutboxController {
    private final NotificationOutboxRepository outbox;
    private final OutboxDispatcherService dispatcher;
    private final NotificationClient client;

    @Value("${app.notifications.enabled:false}")
    private boolean enabled;

    public AdminNotificationOutboxController(
            NotificationOutboxRepository outbox,
            OutboxDispatcherService dispatcher,
            NotificationClient client) {
        this.outbox = outbox;
        this.dispatcher = dispatcher;
        this.client = client;
    }

    @GetMapping("/stats")
    public ResponseEntity<NotificationClient.QueueStats> queueStats() {
        if (!enabled) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(client.queueStats());
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build();
        }
    }

    @GetMapping("/outbox")
    public Page<NotificationOutboxEvent> listOutbox(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int clamped = Math.min(Math.max(size, 1), 100);
        return outbox.findAllByOrderByIdDesc(PageRequest.of(Math.max(page, 0), clamped));
    }

    @PostMapping("/dispatch")
    public DispatchReport dispatchNow() {
        return dispatcher.dispatchPendingBatch();
    }

    @PostMapping("/outbox/{id}/replay")
    public NotificationOutboxEvent replay(@PathVariable Long id) {
        return dispatcher.replayEvent(id);
    }
}
