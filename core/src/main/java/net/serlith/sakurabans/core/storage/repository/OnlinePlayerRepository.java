package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.tables.SbInstances;
import net.serlith.sakurabans.core.storage.dbo.tables.SbOnlinePlayers;
import net.serlith.sakurabans.core.storage.dbo.tables.SbPlayers;
import org.jooq.Condition;
import org.jooq.impl.DSL;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Who is online on which server of the network. The rows of a server count only while
 * {@code sb_instances} has seen it since {@code aliveSince}: one that crashed leaves its rows.
 */
public final class OnlinePlayerRepository {

    private final StorageService storage;

    public OnlinePlayerRepository(final StorageService storage) {
        this.storage = storage;
    }

    public CompletableFuture<Void> add(final UUID uuid, final String instance,
            final Instant since) {
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        return this.storage.writeRetryingConflicts(configuration -> {
            final var dsl = configuration.dsl();
            final int updated = dsl.update(table)
                    .set(table.SINCE, since)
                    .where(table.UUID.eq(uuid))
                    .and(table.INSTANCE_ID.eq(instance))
                    .execute();
            if (updated == 0) {
                dsl.insertInto(table)
                        .set(table.UUID, uuid)
                        .set(table.INSTANCE_ID, instance)
                        .set(table.SINCE, since)
                        .execute();
            }
            return null;
        });
    }

    public CompletableFuture<Void> remove(final UUID uuid, final String instance) {
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        return this.storage.write(configuration -> {
            configuration.dsl().deleteFrom(table)
                    .where(table.UUID.eq(uuid))
                    .and(table.INSTANCE_ID.eq(instance))
                    .execute();
            return null;
        });
    }

    /**
     * What a server has when it starts: nobody but {@code online}. Also removes the rows of
     * servers the registry no longer knows; nothing else ever would.
     */
    public CompletableFuture<Void> replace(final String instance, final Collection<UUID> online,
            final Instant since) {
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        final SbInstances instances = SakuraTables.INSTANCES;
        final List<UUID> players = List.copyOf(online);
        return this.storage.writeRetryingConflicts(configuration -> {
            final var dsl = configuration.dsl();
            dsl.deleteFrom(table)
                    .where(table.INSTANCE_ID.eq(instance))
                    .or(table.INSTANCE_ID.notIn(DSL.select(instances.ID).from(instances)))
                    .execute();
            for (final UUID uuid : players) {
                dsl.insertInto(table)
                        .set(table.UUID, uuid)
                        .set(table.INSTANCE_ID, instance)
                        .set(table.SINCE, since)
                        .execute();
            }
            return null;
        });
    }

    public CompletableFuture<Void> clear(final String instance) {
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        return this.storage.write(configuration -> {
            configuration.dsl().deleteFrom(table).where(table.INSTANCE_ID.eq(instance))
                    .execute();
            return null;
        });
    }

    /** Whether a server other than {@code self}, seen since {@code aliveSince}, has them. */
    public CompletableFuture<Boolean> onlineElsewhere(final UUID uuid, final String self,
            final Instant aliveSince) {
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        return this.storage.read(dsl -> dsl.fetchExists(DSL.selectOne().from(table)
                .where(table.UUID.eq(uuid))
                .and(elsewhere(self, aliveSince))));
    }

    /** Those of {@code uuids} that a server other than {@code self}, seen since then, has. */
    public CompletableFuture<Set<UUID>> onlineElsewhere(final Collection<UUID> uuids,
            final String self, final Instant aliveSince) {
        if (uuids.isEmpty()) {
            return CompletableFuture.completedFuture(Set.of());
        }
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        return this.storage.read(dsl -> Set.copyOf(dsl.selectDistinct(table.UUID).from(table)
                .where(table.UUID.in(uuids))
                .and(elsewhere(self, aliveSince))
                .fetch(table.UUID)));
    }

    /**
     * The last recorded addresses of the players other live servers have (the login records
     * it before the join). A forgotten address isn't among them.
     */
    public CompletableFuture<List<InetAddress>> addressesElsewhere(final String self,
            final Instant aliveSince) {
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        final SbPlayers players = SakuraTables.PLAYERS;
        return this.storage.read(dsl -> dsl.selectDistinct(players.LAST_ADDRESS)
                .from(table)
                .join(players).on(players.UUID.eq(table.UUID))
                .where(players.LAST_ADDRESS.isNotNull())
                .and(elsewhere(self, aliveSince))
                .fetch(players.LAST_ADDRESS));
    }

    private static Condition elsewhere(final String self, final Instant aliveSince) {
        final SbOnlinePlayers table = SakuraTables.ONLINE_PLAYERS;
        final SbInstances instances = SakuraTables.INSTANCES;
        return table.INSTANCE_ID.ne(self)
                .and(table.INSTANCE_ID.in(DSL.select(instances.ID).from(instances)
                        .where(instances.LAST_SEEN_AT.ge(aliveSince))));
    }
}
