package com.mediway.backend.notifications;

import com.mediway.backend.identity.AccountPrincipal;
import com.mediway.backend.notifications.NotificationClient.AppointmentUpdate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AppointmentUpdatesController {
    private final NotificationClient client;
    private final boolean enabled;

    public AppointmentUpdatesController(NotificationClient client,
            @Value("${app.notifications.enabled:false}") boolean enabled) {
        this.client = client;
        this.enabled = enabled;
    }

    @GetMapping("/api/v1/appointments/updates")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public ResponseEntity<List<AppointmentUpdate>> recent(@AuthenticationPrincipal AccountPrincipal caller) {
        if (!enabled || caller.profileId() == null) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        try {
            var updates = client.recentUpdates(caller.role(), caller.profileId());
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(updates);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build();
        }
    }
}
