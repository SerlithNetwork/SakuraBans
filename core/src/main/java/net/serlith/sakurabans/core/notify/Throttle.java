package net.serlith.sakurabans.core.notify;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Throttle {

    private final InstantSource clock;
    private final Cache<String, Instant> last = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofHours(1))
            .build();
    private final Cache<String, Instant> heldUntil = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofHours(1))
            .build();

    public Throttle(final InstantSource clock) {
        this.clock = clock;
    }

    /** False while the key is {@linkplain #hold held}, whatever the interval. */
    public boolean tryAcquire(final String key, final Duration interval) {
        final Instant now = this.clock.instant();
        if (this.held(key, now)) {
            return false;
        }
        final AtomicBoolean acquired = new AtomicBoolean();
        this.last.asMap().compute(key, (ignored, previous) -> {
            if (previous == null || !now.isBefore(previous.plus(interval))) {
                acquired.set(true);
                return now;
            }
            return previous;
        });
        return acquired.get();
    }

    /**
     * No {@link #tryAcquire} of {@code key} succeeds for {@code window} from now. A hold never
     * shortens an earlier, longer one, and doesn't count as an acquisition: the first try after
     * it succeeds.
     */
    public void hold(final String key, final Duration window) {
        final Instant until = this.clock.instant().plus(window);
        this.heldUntil.asMap().merge(key, until,
                (previous, next) -> previous.isAfter(next) ? previous : next);
    }

    public boolean held(final String key) {
        return this.held(key, this.clock.instant());
    }

    private boolean held(final String key, final Instant now) {
        final Instant until = this.heldUntil.getIfPresent(key);
        return until != null && now.isBefore(until);
    }

}
