package net.serlith.sakurabans.core.punish;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.core.storage.repository.AddressRepository;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.concurrent.CompletableFuture;

/**
 * Deletes {@code sb_addresses} rows nothing points at any more, hourly, on the sweeper's lease
 * holder (beside {@link AuditRetention}).
 */
public final class AddressSweep {

    static final Duration INTERVAL = Duration.ofHours(1);
    /**
     * Rows first seen within this period are never swept. A writer inserts a new row and the row
     * that points at it in one transaction, but MySQL's delete reads the newest committed rows
     * while its subqueries may still read an older snapshot, so a just-committed row could look
     * unreferenced; the grace period (also against clock skew between instances) rules that
     * out. An old row referenced again at the very moment it is deleted is harmless: matching
     * goes by hash, and the next sighting of the address inserts the row again.
     */
    static final Duration GRACE = Duration.ofDays(1);
    static final int BATCH = 500;
    private static final int MAX_BATCHES = 50;

    private final AddressRepository addresses;
    private final InstantSource clock;
    private final ComponentLogger logger;
    private volatile Instant lastRun = Instant.MIN;

    public AddressSweep(final AddressRepository addresses, final InstantSource clock,
            final ComponentLogger logger) {
        this.addresses = addresses;
        this.clock = clock;
        this.logger = logger;
    }

    /** The number of rows deleted; 0 when nothing is due. */
    public CompletableFuture<Long> sweepIfDue() {
        final Instant now = this.clock.instant();
        if (now.isBefore(this.lastRun.plus(INTERVAL))) {
            return CompletableFuture.completedFuture(0L);
        }
        this.lastRun = now;
        return this.sweep(now.minus(GRACE), 0, 0L).thenApply(count -> {
            if (count > 0) {
                this.logger.info("Deleted {} addresses nothing refers to any more.", count);
            }
            return count;
        });
    }

    private CompletableFuture<Long> sweep(final Instant cutoff, final int batches,
            final long done) {
        return this.addresses.sweep(cutoff, BATCH).thenCompose(count -> {
            final long total = done + count;
            return count < BATCH || batches + 1 >= MAX_BATCHES
                    ? CompletableFuture.completedFuture(total)
                    : this.sweep(cutoff, batches + 1, total);
        });
    }
}
