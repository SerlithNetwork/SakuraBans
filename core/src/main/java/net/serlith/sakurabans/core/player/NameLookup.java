package net.serlith.sakurabans.core.player;

import net.serlith.sakurabans.core.model.SakuraPlayerProfileView;
import net.serlith.sakurabans.core.storage.repository.PlayerRepository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Names of accounts this instance may never have seen: {@link NameCache} first, then the last
 * name in {@code sb_players}, which fills the cache.
 */
public final class NameLookup {

    private final NameCache names;
    private final PlayerRepository players;

    public NameLookup(final NameCache names, final PlayerRepository players) {
        this.names = names;
        this.players = players;
    }

    /** From memory only. */
    public Optional<String> cached(final UUID uuid) {
        return this.names.name(uuid);
    }

    /**
     * Puts the names of these accounts in the cache. Completes at once when all are there;
     * otherwise after one read per missing account, on the worker. An account unknown to the
     * database, or whose name was erased, stays out of the cache.
     */
    public CompletableFuture<Void> warm(final Collection<UUID> uuids) {
        final List<CompletableFuture<?>> reads = new ArrayList<>();
        for (final UUID uuid : uuids) {
            if (this.names.name(uuid).isEmpty()) {
                reads.add(this.players.profile(uuid).thenAccept(profile -> profile
                        .flatMap(SakuraPlayerProfileView::knownName)
                        .ifPresent(name -> this.names.put(uuid, name))));
            }
        }
        return reads.isEmpty()
                ? CompletableFuture.completedFuture(null)
                : CompletableFuture.allOf(reads.toArray(CompletableFuture[]::new));
    }
}
