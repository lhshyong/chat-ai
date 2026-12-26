package com.picosoft.assistant.core.confirmation.repository;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.picosoft.assistant.core.confirmation.dto.PendingConfirmation;

/**
 * Keeps paused turns in memory and drops them after a time to live. After a restart a
 * paused turn is gone; the session memory then answers its calls with "no result" on the
 * next turn, so the conversation stays valid.
 */
public final class InMemoryPendingConfirmationStore implements PendingConfirmationStore {

    private final Map<String, PendingConfirmation> pending = new ConcurrentHashMap<>();
    private final Duration timeToLive;
    private final Clock clock;

    public InMemoryPendingConfirmationStore(Duration timeToLive) {
        this(timeToLive, Clock.systemUTC());
    }

    InMemoryPendingConfirmationStore(Duration timeToLive, Clock clock) {
        this.timeToLive = timeToLive;
        this.clock = clock;
    }

    @Override
    public void put(PendingConfirmation confirmation) {
        evictExpired();
        pending.put(confirmation.id(), confirmation);
    }

    @Override
    public Optional<PendingConfirmation> take(String id) {
        evictExpired();
        return Optional.ofNullable(id).map(pending::remove);
    }

    private void evictExpired() {
        var cutoff = clock.instant().minus(timeToLive);
        pending.values().removeIf(p -> p.createdAt().isBefore(cutoff));
    }
}
