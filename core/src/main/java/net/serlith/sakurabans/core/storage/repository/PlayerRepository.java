package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.api.model.AddressRecord;
import net.serlith.sakurabans.api.model.NameRecord;
import net.serlith.sakurabans.api.model.PlayerProfileView;
import net.serlith.sakurabans.core.model.*;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.records.SbPlayerAddressesRecord;
import net.serlith.sakurabans.core.storage.dbo.records.SbPlayersRecord;
import net.serlith.sakurabans.core.storage.dbo.tables.SbPlayerAddresses;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.jooq.*;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class PlayerRepository {

    private final StorageService storage;

    public PlayerRepository(final StorageService storage) {
        this.storage = storage;
    }

    public CompletableFuture<Void> recordConnection(final UUID uuid, final String name,
            final Instant at, final @Nullable InetAddress address, final @Nullable String server) {
        final String lower = name.toLowerCase(Locale.ROOT);
        final InetAddress seen = address == null ? null : InetAddresses.normalize(address);
        return this.storage.write(configuration -> {
            final DSLContext dsl = configuration.dsl();
            final Map<Field<?>, Object> update = new HashMap<>();
            update.put(SakuraTables.PLAYERS.LAST_NAME, name);
            update.put(SakuraTables.PLAYERS.LAST_NAME_LOWER, lower);
            update.put(SakuraTables.PLAYERS.LAST_SEEN, at);
            if (seen != null) {
                update.put(SakuraTables.PLAYERS.LAST_ADDRESS, seen);
            }
            dsl.insertInto(SakuraTables.PLAYERS)
                    .set(SakuraTables.PLAYERS.UUID, uuid)
                    .set(SakuraTables.PLAYERS.LAST_NAME, name)
                    .set(SakuraTables.PLAYERS.LAST_NAME_LOWER, lower)
                    .set(SakuraTables.PLAYERS.FIRST_SEEN, at)
                    .set(SakuraTables.PLAYERS.LAST_SEEN, at)
                    .set(SakuraTables.PLAYERS.LAST_ADDRESS, seen)
                    .onDuplicateKeyUpdate()
                    .set(update)
                    .execute();
            dsl.insertInto(SakuraTables.PLAYER_NAMES)
                    .set(SakuraTables.PLAYER_NAMES.UUID, uuid)
                    .set(SakuraTables.PLAYER_NAMES.NAME, name)
                    .set(SakuraTables.PLAYER_NAMES.NAME_LOWER, lower)
                    .set(SakuraTables.PLAYER_NAMES.FIRST_SEEN, at)
                    .set(SakuraTables.PLAYER_NAMES.LAST_SEEN, at)
                    .onDuplicateKeyUpdate()
                    .set(SakuraTables.PLAYER_NAMES.NAME, name)
                    .set(SakuraTables.PLAYER_NAMES.LAST_SEEN, at)
                    .execute();
            if (seen != null) {
                dsl.insertInto(SakuraTables.PLAYER_ADDRESSES)
                        .set(SakuraTables.PLAYER_ADDRESSES.UUID, uuid)
                        .set(SakuraTables.PLAYER_ADDRESSES.ADDRESS, seen)
                        .set(SakuraTables.PLAYER_ADDRESSES.FIRST_SEEN, at)
                        .set(SakuraTables.PLAYER_ADDRESSES.LAST_SEEN, at)
                        .set(SakuraTables.PLAYER_ADDRESSES.LAST_SERVER, server)
                        .onDuplicateKeyUpdate()
                        .set(SakuraTables.PLAYER_ADDRESSES.LAST_SEEN, at)
                        .set(SakuraTables.PLAYER_ADDRESSES.LAST_SERVER, server)
                        .execute();
            }
            return null;
        });
    }

    public CompletableFuture<Optional<PlayerProfileView>> profile(final UUID uuid) {
        return this.storage.read(dsl -> dsl.selectFrom(SakuraTables.PLAYERS)
                .where(SakuraTables.PLAYERS.UUID.eq(uuid))
                .fetchOptional()
                .map(PlayerRepository::toProfile));
    }

    public CompletableFuture<Optional<PlayerProfileView>> profile(final String name) {
        return this.storage.read(dsl -> dsl.selectFrom(SakuraTables.PLAYERS)
                .where(SakuraTables.PLAYERS.LAST_NAME_LOWER.eq(name.toLowerCase(Locale.ROOT)))
                .orderBy(SakuraTables.PLAYERS.LAST_SEEN.desc())
                .limit(1)
                .fetchOptional()
                .map(PlayerRepository::toProfile));
    }

    public CompletableFuture<List<PlayerProfileView>> recentlySeen(final int limit) {
        return this.storage.read(dsl -> dsl.selectFrom(SakuraTables.PLAYERS)
                .orderBy(SakuraTables.PLAYERS.LAST_SEEN.desc(), SakuraTables.PLAYERS.UUID)
                .limit(limit)
                .fetch(PlayerRepository::toProfile));
    }

    public CompletableFuture<Optional<UUID>> lastUuid(final String name) {
        return this.storage.read(dsl -> dsl.select(SakuraTables.PLAYER_NAMES.UUID)
                .from(SakuraTables.PLAYER_NAMES)
                .where(SakuraTables.PLAYER_NAMES.NAME_LOWER.eq(name.toLowerCase(Locale.ROOT)))
                .orderBy(SakuraTables.PLAYER_NAMES.LAST_SEEN.desc())
                .limit(1)
                .fetchOptional(SakuraTables.PLAYER_NAMES.UUID));
    }

    public CompletableFuture<List<NameRecord>> names(final UUID uuid) {
        return this.storage.read(dsl -> dsl.selectFrom(SakuraTables.PLAYER_NAMES)
                .where(SakuraTables.PLAYER_NAMES.UUID.eq(uuid))
                .orderBy(SakuraTables.PLAYER_NAMES.LAST_SEEN.desc())
                .fetch(row -> (NameRecord) new SakuraNameRecord(row.name(), row.firstSeen(),
                        row.lastSeen())));
    }

    public CompletableFuture<List<AddressRecord>> addresses(final UUID uuid) {
        return this.storage.read(dsl -> addressesQuery(dsl, uuid)
                .fetch(row -> (AddressRecord) new SakuraAddressRecord(row.address(),
                        row.firstSeen(), row.lastSeen(), row.lastServer())));
    }

    static ResultQuery<SbPlayerAddressesRecord> addressesQuery(final DSLContext dsl,
            final UUID uuid) {
        final SbPlayerAddresses known = SakuraTables.PLAYER_ADDRESSES;
        return dsl.selectFrom(known)
                .where(known.UUID.eq(uuid))
                .orderBy(known.LAST_SEEN.desc());
    }

    public CompletableFuture<List<PlayerProfileView>> accountsAt(final InetAddress address) {
        final InetAddress normalized = InetAddresses.normalize(address);
        return this.storage.read(dsl -> accountsAtQuery(dsl, normalized)
                .fetch(PlayerRepository::toProfile));
    }

    static ResultQuery<Record> accountsAtQuery(final DSLContext dsl, final InetAddress address) {
        return dsl.select(SakuraTables.PLAYERS.fields())
                .from(SakuraTables.PLAYERS)
                .join(SakuraTables.PLAYER_ADDRESSES)
                .on(SakuraTables.PLAYER_ADDRESSES.UUID.eq(SakuraTables.PLAYERS.UUID))
                .where(SakuraTables.PLAYER_ADDRESSES.ADDRESS.eq(address))
                .orderBy(SakuraTables.PLAYER_ADDRESSES.LAST_SEEN.desc());
    }

    public CompletableFuture<Integer> forget(final UUID uuid, final @Nullable InetAddress address,
            final Actor actor, final Instant at) {
        final InetAddress one = address == null ? null : InetAddresses.normalize(address);
        return this.storage.write(configuration -> {
            final DSLContext dsl = configuration.dsl();
            final SbPlayerAddresses known = SakuraTables.PLAYER_ADDRESSES;
            final Condition which = one == null
                    ? known.UUID.eq(uuid)
                    : known.UUID.eq(uuid).and(known.ADDRESS.eq(one));
            final List<InetAddress> removed = dsl.select(known.ADDRESS).from(known)
                    .where(which)
                    .fetch(known.ADDRESS);
            if (removed.isEmpty()) {
                return 0;
            }
            dsl.deleteFrom(known).where(which).execute();
            final Condition last = one == null
                    ? SakuraTables.PLAYERS.LAST_ADDRESS.isNotNull()
                    : SakuraTables.PLAYERS.LAST_ADDRESS.eq(one);
            dsl.update(SakuraTables.PLAYERS)
                    .setNull(SakuraTables.PLAYERS.LAST_ADDRESS)
                    .where(SakuraTables.PLAYERS.UUID.eq(uuid))
                    .and(last)
                    .execute();
            for (final InetAddress forgotten : removed) {
                AuditRepository.append(dsl, at, actor, AuditAction.FORGET_ADDRESS,
                        SubjectType.PLAYER, uuid.toString(), AuditValues.address(forgotten),
                        null);
            }
            return removed.size();
        });
    }

    public record Link(PlayerProfileView account, List<InetAddress> shared) {
    }

    public CompletableFuture<List<Link>> links(final UUID uuid, final AltPolicy policy,
            final Instant now) {
        if (policy.allowedAccounts().contains(uuid)) {
            return CompletableFuture.completedFuture(List.of());
        }
        return this.storage.read(dsl -> {
            final Map<UUID, PlayerProfileView> accounts = new LinkedHashMap<>();
            final Map<UUID, List<InetAddress>> shared = new HashMap<>();
            final Field<InetAddress> address = others().ADDRESS;
            linksQuery(dsl, uuid, policy, now).fetch().forEach(row -> {
                final PlayerProfileView account = toProfile(row);
                accounts.putIfAbsent(account.uuid(), account);
                shared.computeIfAbsent(account.uuid(), ignored -> new ArrayList<>())
                        .add(row.get(address));
            });
            final List<Link> links = new ArrayList<>();
            accounts.forEach((id, account) ->
                    links.add(new Link(account, List.copyOf(shared.get(id)))));
            return List.copyOf(links);
        });
    }

    /**
     * The accounts recorded on {@code address}, the last seen there first: what {@link #links}
     * finds for an account, asked from the address. An allowed address links nobody.
     */
    public CompletableFuture<List<Link>> linksAt(final InetAddress address, final AltPolicy policy,
            final Instant now) {
        final InetAddress normalized = InetAddresses.normalize(address);
        if (policy.addressAllowed(normalized)) {
            return CompletableFuture.completedFuture(List.of());
        }
        return this.storage.read(dsl -> {
            final SbPlayerAddresses known = SakuraTables.PLAYER_ADDRESSES;
            final List<Condition> conditions = new ArrayList<>(List.of(
                    known.ADDRESS.eq(normalized),
                    ApplicabilityConditions.counts(known, policy, now)));
            if (!policy.allowedAccounts().isEmpty()) {
                conditions.add(known.UUID.notIn(policy.allowedAccounts()));
            }
            return dsl.select(SakuraTables.PLAYERS.fields())
                    .from(SakuraTables.PLAYERS)
                    .join(known).on(known.UUID.eq(SakuraTables.PLAYERS.UUID))
                    .where(DSL.and(conditions))
                    .orderBy(known.LAST_SEEN.desc(), SakuraTables.PLAYERS.UUID)
                    .fetch(row -> new Link(toProfile(row), List.of(normalized)));
        });
    }

    /**
     * {@link #linksAt} for several addresses in one query: the accounts recorded on each.
     * An address nobody counts on has no entry.
     */
    public CompletableFuture<Map<InetAddress, List<PlayerProfileView>>> recordedOn(
            final Collection<InetAddress> addresses, final AltPolicy policy, final Instant now) {
        final List<InetAddress> asked = addresses.stream()
                .map(InetAddresses::normalize)
                .filter(address -> !policy.addressAllowed(address))
                .distinct()
                .toList();
        if (asked.isEmpty()) {
            return CompletableFuture.completedFuture(Map.of());
        }
        return this.storage.read(dsl -> {
            final SbPlayerAddresses known = SakuraTables.PLAYER_ADDRESSES;
            final List<Condition> conditions = new ArrayList<>(List.of(
                    known.ADDRESS.in(asked),
                    ApplicabilityConditions.counts(known, policy, now)));
            if (!policy.allowedAccounts().isEmpty()) {
                conditions.add(known.UUID.notIn(policy.allowedAccounts()));
            }
            final Map<InetAddress, List<PlayerProfileView>> found = new LinkedHashMap<>();
            dsl.select(SakuraTables.PLAYERS.fields()).select(known.ADDRESS)
                    .from(SakuraTables.PLAYERS)
                    .join(known).on(known.UUID.eq(SakuraTables.PLAYERS.UUID))
                    .where(DSL.and(conditions))
                    .orderBy(SakuraTables.PLAYERS.UUID)
                    .forEach(row -> found.computeIfAbsent(row.get(known.ADDRESS),
                            ignored -> new ArrayList<>()).add(toProfile(row)));
            return found;
        });
    }

    /** The accounts that share an address with {@code uuid}, one row per shared address. */
    static ResultQuery<Record> linksQuery(final DSLContext dsl, final UUID uuid,
            final AltPolicy policy, final Instant now) {
        final SbPlayerAddresses mine = SakuraTables.PLAYER_ADDRESSES.as("sb_mine");
        final SbPlayerAddresses others = others();
        final List<Condition> conditions = new ArrayList<>(List.of(mine.UUID.eq(uuid),
                others.UUID.ne(uuid), ApplicabilityConditions.counts(mine, policy, now),
                ApplicabilityConditions.counts(others, policy, now)));
        if (!policy.allowedAccounts().isEmpty()) {
            conditions.add(others.UUID.notIn(policy.allowedAccounts()));
        }
        return dsl.select(SakuraTables.PLAYERS.fields()).select(others.ADDRESS)
                .from(SakuraTables.PLAYERS)
                .join(others).on(others.UUID.eq(SakuraTables.PLAYERS.UUID))
                .join(mine).on(mine.ADDRESS.eq(others.ADDRESS))
                .where(DSL.and(conditions))
                .orderBy(SakuraTables.PLAYERS.LAST_SEEN.desc(), others.ADDRESS);
    }

    private static SbPlayerAddresses others() {
        return SakuraTables.PLAYER_ADDRESSES.as("sb_others");
    }

    private static PlayerProfileView toProfile(final Record row) {
        final SbPlayersRecord player = row.into(SakuraTables.PLAYERS);
        return new SakuraPlayerProfileView(player.uuid(), player.lastName(), player.firstSeen(),
                player.lastSeen(), player.lastAddress());
    }
}
