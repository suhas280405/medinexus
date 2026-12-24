package com.mediway.backend.scheduling;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingIdempotencyRepository extends JpaRepository<BookingIdempotencyKey, Long> {
    Optional<BookingIdempotencyKey> findByActorAccountIdAndScopeAndIdempotencyKey(
            Long actorAccountId, String scope, String idempotencyKey);
}
