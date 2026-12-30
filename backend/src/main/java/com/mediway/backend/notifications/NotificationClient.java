package com.mediway.backend.notifications;

import com.mediway.backend.identity.Account.Role;
import java.util.List;

public interface NotificationClient {
    enum Delivery { QUEUED, DELIVERED }

    record QueueStats(long queued, long stalled, long oldestQueuedSeconds, long stallThresholdSeconds) { }
    record AppointmentUpdate(String eventId, String message, String appointmentStart, String clinicTimezone) { }

    List<AppointmentUpdate> recentUpdates(Role role, long profileId);
    QueueStats queueStats();
    Delivery dispatch(NotificationContract contract);
    Delivery checkDelivery(String eventId);
}
