package net.serlith.sakurabans.core.player;

import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.serlith.sakurabans.api.model.AddressRangeVictim;
import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.CompositeVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.core.platform.OnlinePlayer;
import net.serlith.sakurabans.core.platform.Platform;
import net.serlith.sakurabans.core.storage.repository.OnlinePlayerRepository;
import net.serlith.sakurabans.core.util.Futures;
import net.serlith.sakurabans.core.util.InetAddresses;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Who is online anywhere on the network: this server's players from the platform, the other
 * servers' from the rows each one keeps of its own players ({@code sb_online_players}). A
 * server's rows count while the instance registry has seen it within {@code alive}.
 */
public final class OnlinePresence {

    private final Platform platform;
    private final OnlinePlayerRepository repository;
    private final Supplier<Optional<String>> instance;
    private final Duration alive;
    private final InstantSource clock;
    private final ComponentLogger logger;
    private final Object lock = new Object();
    // One write after the other: a quit right after a join must not be overtaken by it.
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    private boolean started;

    /** {@code instance}: this server's id in the instance registry, once it has one. */
    public OnlinePresence(final Platform platform, final OnlinePlayerRepository repository,
            final Supplier<Optional<String>> instance, final Duration alive,
            final InstantSource clock, final ComponentLogger logger) {
        this.platform = platform;
        this.repository = repository;
        this.instance = instance;
        this.alive = alive;
        this.clock = clock;
        this.logger = logger;
    }

    /**
     * Replaces this server's rows (a crash left the old ones) with who is online now. A
     * failure is logged; the returned future never fails.
     */
    public CompletableFuture<Void> start() {
        final String self = this.instance.get().orElse(null);
        if (self == null) {
            return CompletableFuture.completedFuture(null);
        }
        final List<UUID> online = this.platform.onlinePlayers().stream()
                .map(OnlinePlayer::uuid).distinct().toList();
        synchronized (this.lock) {
            this.started = true;
        }
        return this.write(() -> this.repository.replace(self, online, this.clock.instant()),
                "list this server's online players");
    }

    /** Removes this server's rows. A failure is logged; the returned future never fails. */
    public CompletableFuture<Void> stop() {
        final String self = this.instance.get().orElse(null);
        synchronized (this.lock) {
            if (!this.started || self == null) {
                return CompletableFuture.completedFuture(null);
            }
        }
        final CompletableFuture<Void> cleared = this.write(
                () -> this.repository.clear(self), "remove this server's online players");
        synchronized (this.lock) {
            this.started = false;
        }
        return cleared;
    }

    /** Like {@link #quit}: written off the calling thread; the future never fails. */
    public CompletableFuture<Void> joined(final UUID uuid) {
        final String self = this.instance.get().orElse(null);
        return self == null ? CompletableFuture.completedFuture(null) : this.write(
                () -> this.repository.add(uuid, self, this.clock.instant()),
                "list " + uuid + " as online");
    }

    public CompletableFuture<Void> quit(final UUID uuid) {
        final String self = this.instance.get().orElse(null);
        return self == null ? CompletableFuture.completedFuture(null) : this.write(
                () -> this.repository.remove(uuid, self), "list " + uuid + " as offline");
    }

    /**
     * Whether a kick of {@code victim} would reach somebody: the player is online here or on
     * another live server; for an address or a range, a player with such an address is (the
     * other servers' players by their last recorded address).
     */
    public CompletableFuture<Boolean> online(final Victim victim) {
        final UUID uuid = switch (victim) {
            case PlayerVictim player -> player.uuid();
            case CompositeVictim composite -> composite.uuid();
            default -> null;
        };
        final Predicate<InetAddress> address = switch (victim) {
            case AddressVictim single -> same(single.address());
            case CompositeVictim composite -> same(composite.address());
            case AddressRangeVictim range -> range::contains;
            default -> null;
        };
        if (uuid != null && this.platform.player(uuid).isPresent()) {
            return CompletableFuture.completedFuture(true);
        }
        if (address != null && this.platform.onlinePlayers().stream()
                .anyMatch(player -> address.test(InetAddresses.normalize(player.address())))) {
            return CompletableFuture.completedFuture(true);
        }
        final String self = this.instance.get().orElse("");
        final Instant aliveSince = this.clock.instant().minus(this.alive);
        final CompletableFuture<Boolean> player = uuid == null
                ? CompletableFuture.completedFuture(false)
                : this.repository.onlineElsewhere(uuid, self, aliveSince);
        return player.thenCompose(found -> found || address == null
                ? CompletableFuture.completedFuture(found)
                : this.repository.addressesElsewhere(self, aliveSince)
                        .thenApply(addresses -> addresses.stream()
                                .anyMatch(known -> address.test(InetAddresses.normalize(known)))));
    }

    /** Those of {@code uuids} that are online here or on another live server. */
    public CompletableFuture<Set<UUID>> online(final Collection<UUID> uuids) {
        final Set<UUID> here = new HashSet<>();
        final List<UUID> others = new ArrayList<>();
        for (final UUID uuid : uuids) {
            if (this.platform.player(uuid).isPresent()) {
                here.add(uuid);
            } else {
                others.add(uuid);
            }
        }
        return this.repository.onlineElsewhere(others, this.instance.get().orElse(""),
                        this.clock.instant().minus(this.alive))
                .thenApply(elsewhere -> {
                    here.addAll(elsewhere);
                    return Set.copyOf(here);
                });
    }

    private static Predicate<InetAddress> same(final InetAddress address) {
        final InetAddress normalized = InetAddresses.normalize(address);
        return normalized::equals;
    }

    private CompletableFuture<Void> write(
            final Supplier<CompletableFuture<Void>> work, final String what) {
        synchronized (this.lock) {
            if (!this.started) {
                return CompletableFuture.completedFuture(null);
            }
            this.writes = this.writes.thenCompose(ignored -> this.attempt(work, what));
            return this.writes;
        }
    }

    // Never fails: a failed write must not stop the ones queued behind it.
    private CompletableFuture<Void> attempt(final Supplier<CompletableFuture<Void>> work,
            final String what) {
        CompletableFuture<Void> written;
        try {
            written = work.get();
        } catch (final RuntimeException e) {
            written = CompletableFuture.failedFuture(e);
        }
        return Futures.logged(written, this.logger, what).exceptionally(failure -> null);
    }
}
