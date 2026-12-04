package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.api.model.AddressRecord;
import net.serlith.sakurabans.api.model.KnownAddress;
import net.serlith.sakurabans.api.model.NameRecord;
import net.serlith.sakurabans.api.model.PlayerProfileView;
import net.serlith.sakurabans.core.model.*;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.records.SbPlayerAddressesRecord;
import net.serlith.sakurabans.core.storage.dbo.records.SbPlayersRecord;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAddresses;
import net.serlith.sakurabans.core.storage.dbo.tables.SbPlayerAddresses;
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
    private final AddressHasher hasher;

    public PlayerRepository(final StorageService storage, final AddressHasher hasher) {
        this.storage = storage;
        this.hasher = hasher;
    }

    public CompletableFuture<Void> recordConnection(final UUID uuid, final String name,
            final Instant at, final @Nullable InetAddress address, final @Nullable String server) {
        final String lower = name.toLowerCase(Locale.ROOT);
        // Every statement is an upsert, so a transaction that lost a race can simply run again.
        return this.storage.writeRetryingConflicts(configuration -> {
            final DSLContext dsl = configuration.dsl();
            final byte[] hash = address == null ? null
                    : AddressRepository.upsert(dsl, this.hasher, address, at);
            final Map<Field<?>, Object> update = new HashMap<>();
            update.put(SakuraTables.PLAYERS.LAST_NAME, name);
            update.put(SakuraTables.PLAYERS.LAST_NAME_LOWER, lower);
            update.put(SakuraTables.PLAYERS.LAST_SEEN, at);
            if (hash != null) {
                update.put(SakuraTables.PLAYERS.LAST_ADDRESS_HASH, hash);
            }
            dsl.insertInto(SakuraTables.PLAYERS)
                    .set(SakuraTables.PLAYERS.UUID, uuid)
                    .set(SakuraTables.PLAYERS.LAST_NAME, name)
                    .set(SakuraTables.PLAYERS.LAST_NAME_LOWER, lower)
                    .set(SakuraTables.PLAYERS.FIRST_SEEN, at)
                    .set(SakuraTables.PLAYERS.LAST_SEEN, at)
                    .set(SakuraTables.PLAYERS.LAST_ADDRESS_HASH, hash)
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
            if (hash != null) {
                dsl.insertInto(SakuraTables.PLAYER_ADDRESSES)
                        .set(SakuraTables.PLAYER_ADDRESSES.UUID, uuid)
                        .set(SakuraTables.PLAYER_ADDRESSES.ADDRESS_HASH, hash)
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
        return this.storage.read(dsl -> profiles(dsl)
                .where(SakuraTables.PLAYERS.UUID.eq(uuid))
                .fetchOptional()
                .map(PlayerRepository::toProfile));
    }

    public CompletableFuture<Optional<PlayerProfileView>> profile(final String name) {
        return this.storage.read(dsl -> profiles(dsl)
                .where(SakuraTables.PLAYERS.LAST_NAME_LOWER.eq(name.toLowerCase(Locale.ROOT)))
                .orderBy(SakuraTables.PLAYERS.LAST_SEEN.desc())
                .limit(1)
                .fetchOptional()
                .map(PlayerRepository::toProfile));
    }

    /** Players with the plaintext of their last address (null when redacted). */
    private static SelectJoinStep<Record> profiles(final DSLContext dsl,
            final Field<?>... extra) {
        final SbAddresses last = lastAddress();
        return dsl.select(SakuraTables.PLAYERS.fields()).select(last.ADDRESS).select(extra)
                .from(SakuraTables.PLAYERS)
                .leftJoin(last).on(last.HASH.eq(SakuraTables.PLAYERS.LAST_ADDRESS_HASH));
    }

    private static SbAddresses lastAddress() {
        return SakuraTables.ADDRESSES.as("sb_last_address");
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
        return this.storage.read(dsl -> addressesQuery(dsl, uuid).fetch(row -> {
            final SbPlayerAddressesRecord r = row.into(SakuraTables.PLAYER_ADDRESSES);
            return (AddressRecord) new SakuraAddressRecord(
                    AddressRepository.hex(r.addressHash()),
                    row.get(SakuraTables.ADDRESSES.ADDRESS), r.firstSeen(), r.lastSeen(),
                    r.lastServer());
        }));
    }

    static ResultQuery<Record> addressesQuery(final DSLContext dsl, final UUID uuid) {
        final SbPlayerAddresses known = SakuraTables.PLAYER_ADDRESSES;
        final SbAddresses a = SakuraTables.ADDRESSES;
        return dsl.select(known.fields()).select(a.ADDRESS)
                .from(known)
                .leftJoin(a).on(a.HASH.eq(known.ADDRESS_HASH))
                .where(known.UUID.eq(uuid))
                .orderBy(known.LAST_SEEN.desc());
    }

    public CompletableFuture<List<PlayerProfileView>> accountsAt(final InetAddress address) {
        final byte[] hash = this.hasher.hash(address);
        return this.storage.read(dsl -> accountsAtQuery(dsl, hash)
                .fetch(PlayerRepository::toProfile));
    }

    static ResultQuery<Record> accountsAtQuery(final DSLContext dsl, final byte[] hash) {
        return profiles(dsl)
                .join(SakuraTables.PLAYER_ADDRESSES)
                .on(SakuraTables.PLAYER_ADDRESSES.UUID.eq(SakuraTables.PLAYERS.UUID))
                .where(SakuraTables.PLAYER_ADDRESSES.ADDRESS_HASH.eq(hash))
                .orderBy(SakuraTables.PLAYER_ADDRESSES.LAST_SEEN.desc());
    }

    public CompletableFuture<Integer> forget(final UUID uuid, final @Nullable InetAddress address,
            final Actor actor, final Instant at) {
        return this.storage.write(configuration -> {
            final DSLContext dsl = configuration.dsl();
            final SbPlayerAddresses known = SakuraTables.PLAYER_ADDRESSES;
            final byte[] hash = address == null ? null : this.hasher.hash(address);
            final Condition which = hash == null
                    ? known.UUID.eq(uuid)
                    : known.UUID.eq(uuid).and(known.ADDRESS_HASH.eq(hash));
            final List<byte[]> removed = dsl.select(known.ADDRESS_HASH).from(known)
                    .where(which)
                    .fetch(known.ADDRESS_HASH);
            if (removed.isEmpty()) {
                return 0;
            }
            dsl.deleteFrom(known).where(which).execute();
            final Condition last = hash == null
                    ? SakuraTables.PLAYERS.LAST_ADDRESS_HASH.isNotNull()
                    : SakuraTables.PLAYERS.LAST_ADDRESS_HASH.eq(hash);
            dsl.update(SakuraTables.PLAYERS)
                    .setNull(SakuraTables.PLAYERS.LAST_ADDRESS_HASH)
                    .where(SakuraTables.PLAYERS.UUID.eq(uuid))
                    .and(last)
                    .execute();
            // The audit names each address by a token; the sb_addresses rows stay until the
            // orphan sweep finds nothing pointing at them.
            for (final byte[] forgotten : removed) {
                AuditRepository.append(dsl, at, actor, AuditAction.FORGET_ADDRESS,
                        SubjectType.PLAYER, uuid.toString(), AuditValues.address(forgotten),
                        null);
            }
            return removed.size();
        });
    }

    public record Link(PlayerProfileView account, List<KnownAddress> shared) {
    }

    public CompletableFuture<List<Link>> links(final UUID uuid, final AltPolicy policy,
            final Instant now) {
        if (policy.allowedAccounts().contains(uuid)) {
            return CompletableFuture.completedFuture(List.of());
        }
        return this.storage.read(dsl -> {
            final Map<UUID, PlayerProfileView> accounts = new LinkedHashMap<>();
            final Map<UUID, List<KnownAddress>> shared = new HashMap<>();
            final Field<byte[]> hash = others().ADDRESS_HASH;
            final Field<InetAddress> address = sharedAddress().ADDRESS;
            linksQuery(dsl, uuid, policy, now).fetch().forEach(row -> {
                final PlayerProfileView account = toProfile(row);
                accounts.putIfAbsent(account.uuid(), account);
                shared.computeIfAbsent(account.uuid(), ignored -> new ArrayList<>())
                        .add(AddressRepository.known(row.get(hash), row.get(address)));
            });
            final List<Link> links = new ArrayList<>();
            accounts.forEach((id, account) ->
                    links.add(new Link(account, List.copyOf(shared.get(id)))));
            return List.copyOf(links);
        });
    }

    /**
     * The accounts that share an address hash with {@code uuid}, each row with the shared hash
     * and its address (null when redacted), for {@code /alts}.
     */
    static ResultQuery<Record> linksQuery(final DSLContext dsl, final UUID uuid,
            final AltPolicy policy, final Instant now) {
        final SbPlayerAddresses mine = SakuraTables.PLAYER_ADDRESSES.as("sb_mine");
        final SbPlayerAddresses others = others();
        final SbAddresses shownAddress = sharedAddress();
        final List<Condition> conditions = new ArrayList<>(List.of(mine.UUID.eq(uuid),
                others.UUID.ne(uuid), ApplicabilityConditions.counts(mine, policy, now),
                ApplicabilityConditions.counts(others, policy, now)));
        if (!policy.allowedAccounts().isEmpty()) {
            conditions.add(others.UUID.notIn(policy.allowedAccounts()));
        }
        return profiles(dsl, others.ADDRESS_HASH, shownAddress.ADDRESS)
                .join(others).on(others.UUID.eq(SakuraTables.PLAYERS.UUID))
                .join(mine).on(mine.ADDRESS_HASH.eq(others.ADDRESS_HASH))
                .leftJoin(shownAddress).on(shownAddress.HASH.eq(others.ADDRESS_HASH))
                .where(DSL.and(conditions))
                .orderBy(SakuraTables.PLAYERS.LAST_SEEN.desc(), shownAddress.ADDRESS,
                        others.ADDRESS_HASH);
    }

    private static SbPlayerAddresses others() {
        return SakuraTables.PLAYER_ADDRESSES.as("sb_others");
    }

    private static SbAddresses sharedAddress() {
        return SakuraTables.ADDRESSES.as("sb_shared_address");
    }

    private static PlayerProfileView toProfile(final Record row) {
        final SbPlayersRecord player = row.into(SakuraTables.PLAYERS);
        // An erase leaves a marker as the name and an empty lower-case name: no name is known.
        return new SakuraPlayerProfileView(player.uuid(),
                player.lastNameLower().isEmpty() ? null : player.lastName(), player.firstSeen(),
                player.lastSeen(), row.get(lastAddress().ADDRESS));
    }
}
