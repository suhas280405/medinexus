package com.mediway.backend.notifications;

import com.mediway.backend.notifications.NotificationClient.Delivery;
import com.mediway.backend.notifications.NotificationOutboxEvent.Status;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Relays committed outbox events to the Go notification microservice outside long DB locks.
 * Supports exponential retry backoff and dead-letter quarantine for inspectability and manual replay.
 */
@Service
public class OutboxDispatcherService {
    private static final Logger log = LoggerFactory.getLogger(OutboxDispatcherService.class);

    public record DispatchReport(int claimed, int sent, int deferred, int deadLettered, int accepted) { }

    private record Claim(NotificationContract contract, Long id, long version, boolean poll) { }

    private final NotificationOutboxRepository outbox;
    private final NotificationClient client;
    private final TransactionTemplate tx;

    @Value("${app.notifications.enabled:false}")
    private boolean notificationsEnabled = false;

    @Value("${app.notifications.max-attempts:5}")
    private int maxAttempts = 5;

    public OutboxDispatcherService(
            NotificationOutboxRepository outbox,
            NotificationClient client,
            PlatformTransactionManager txManager) {
        this.outbox = outbox;
        this.client = client;
        this.tx = new TransactionTemplate(txManager);
    }

    @Scheduled(fixedDelayString = "${app.notifications.poll-interval-ms:5000}")
    public void scheduledPoll() {
        if (!notificationsEnabled) {
            return;
        }
        dispatchPendingBatch();
    }

    public DispatchReport dispatchPendingBatch() {
        List<Claim> claims = tx.execute(status -> {
            LocalDateTime now = LocalDateTime.now();
            List<NotificationOutboxEvent> due = outbox.claimable(now);
            List<Long> polls = due.stream().filter(e -> e.getStatus() == Status.ACCEPTED)
                    .map(NotificationOutboxEvent::getId).toList();
            for (NotificationOutboxEvent event : due) {
                event.setStatus(Status.PROCESSING);
                // A full batch has 20 requests with a three-second timeout per request.
                event.setNextAttemptAt(now.plusMinutes(2));
            }
            outbox.flush();
            return due.stream().map(e -> new Claim(NotificationContract.from(e), e.getId(),
                    e.getVersion(), polls.contains(e.getId()))).toList();
        });

        int sent = 0;
        int accepted = 0;
        int deferred = 0;
        int deadLettered = 0;
        for (Claim claim : claims) {
            Delivery delivery = null;
            String error = null;
            try {
                delivery = claim.poll() ? client.checkDelivery(claim.contract().eventId())
                        : client.dispatch(claim.contract());
            } catch (RuntimeException ex) {
                error = ex.getMessage();
                log.warn("outbox_dispatch_failed outboxId={} eventId={}", claim.id(), claim.contract().eventId());
            }
            Delivery result = delivery;
            String failure = error;
            Status status = tx.execute(s -> finish(claim, result, failure));
            if (status == Status.SENT) {
                sent++;
            } else if (status == Status.ACCEPTED) {
                accepted++;
            } else if (status == Status.DEAD_LETTER) {
                deadLettered++;
            } else if (status == Status.PENDING) {
                deferred++;
            }
        }
        return new DispatchReport(claims.size(), sent, deferred, deadLettered, accepted);
    }

    public NotificationOutboxEvent replayEvent(Long outboxId) {
        return tx.execute(s -> {
            NotificationOutboxEvent event = outbox.findForUpdate(outboxId)
                    .orElseThrow(() -> new IllegalArgumentException("Outbox event not found"));
            LocalDateTime now = LocalDateTime.now();
            event.setStatus(Status.PENDING);
            event.setAttempts(0);
            event.setSentAt(null);
            event.setNextAttemptAt(now);
            event.setLastError(null);
            event.setUpdatedAt(now);
            return outbox.save(event);
        });
    }

    private Status finish(Claim claim, Delivery delivery, String rawError) {
        NotificationOutboxEvent event = outbox.findForUpdate(claim.id()).orElse(null);
        // A later claim or admin replay supersedes this HTTP response.
        if (event == null || event.getVersion() != claim.version() || event.getStatus() != Status.PROCESSING) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        if (delivery != null) {
            event.setLastError(null);
            if (delivery == Delivery.DELIVERED) {
                event.setStatus(Status.SENT);
                event.setSentAt(now);
                event.setAttempts(event.getAttempts() + 1);
            } else {
                event.setStatus(Status.ACCEPTED);
                event.setNextAttemptAt(now.plusSeconds(5));
            }
            return event.getStatus();
        }
        int nextAttemptCount = event.getAttempts() + 1;
        event.setAttempts(nextAttemptCount);
        event.setLastError(rawError != null && rawError.length() > 500 ? rawError.substring(0, 500) : rawError);
        event.setUpdatedAt(now);
        boolean dlq = nextAttemptCount >= Math.max(1, maxAttempts);
        if (dlq) {
            event.setStatus(Status.DEAD_LETTER);
        } else {
            event.setStatus(Status.PENDING);
            long delaySeconds = (long) Math.min(300, Math.pow(2, nextAttemptCount));
            event.setNextAttemptAt(now.plusSeconds(delaySeconds));
        }
        return event.getStatus();
    }
}
