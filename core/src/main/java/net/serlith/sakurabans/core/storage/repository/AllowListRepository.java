package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.allow.AllowEntry;
import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.core.model.AuditAction;
import net.serlith.sakurabans.core.model.SakuraAllowedAddress;
import net.serlith.sakurabans.core.model.SakuraAllowedPlayer;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.records.SbAllowedAddressesRecord;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAddresses;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAllowedAddresses;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class AllowListRepository {

    private final StorageService storage;
    private final AddressHasher hasher;

    public AllowListRepository(final StorageService storage, final AddressHasher hasher) {
        this.storage = storage;
        this.hasher = hasher;
    }

    public CompletableFuture<List<AllowEntry>> entries() {
        return this.storage.read(dsl -> {
            final List<AllowEntry> entries = new ArrayList<>();
            dsl.selectFrom(SakuraTables.ALLOWED_PLAYERS).fetch().forEach(row -> entries.add(
                    new SakuraAllowedPlayer(row.uuid(), StoredOperator.actor(row.addedByKind(),
                            row.addedByUuid(), row.addedByName(), row.addedBySource()),
                            row.addedAt(), row.note())));
            final SbAllowedAddresses allowed = SakuraTables.ALLOWED_ADDRESSES;
            final SbAddresses a = SakuraTables.ADDRESSES;
            dsl.select(allowed.fields()).select(a.ADDRESS).from(allowed)
                    .leftJoin(a).on(a.HASH.eq(allowed.ADDRESS_HASH))
                    .fetch()
                    .forEach(found -> {
                        final SbAllowedAddressesRecord row = found.into(allowed);
                        entries.add(new SakuraAllowedAddress(
                                AddressRepository.hex(row.addressHash()), found.get(a.ADDRESS),
                                StoredOperator.actor(row.addedByKind(), row.addedByUuid(),
                                        row.addedByName(), row.addedBySource()),
                                row.addedAt(), row.note()));
                    });
            entries.sort(Comparator.comparing(AllowEntry::addedAt).reversed());
            return List.copyOf(entries);
        });
    }

    public CompletableFuture<Boolean> add(final UUID uuid, final Actor actor, final Instant at,
            final @Nullable String note) {
        final StoredOperator by = StoredOperator.of(actor.operator());
        return this.storage.writeRetryingConflicts(configuration -> {
            final boolean added = configuration.dsl().insertInto(SakuraTables.ALLOWED_PLAYERS)
                    .set(SakuraTables.ALLOWED_PLAYERS.UUID, uuid)
                    .set(SakuraTables.ALLOWED_PLAYERS.ADDED_BY_KIND, by.kind())
                    .set(SakuraTables.ALLOWED_PLAYERS.ADDED_BY_UUID, by.uuid())
                    .set(SakuraTables.ALLOWED_PLAYERS.ADDED_BY_NAME, by.name())
                    .set(SakuraTables.ALLOWED_PLAYERS.ADDED_BY_SOURCE, actor.source())
                    .set(SakuraTables.ALLOWED_PLAYERS.ADDED_AT, at)
                    .set(SakuraTables.ALLOWED_PLAYERS.NOTE, note)
                    .onConflictDoNothing()
                    .execute() == 1;
            if (added) {
                AuditRepository.append(configuration.dsl(), at, actor, AuditAction.ALLOW,
                        SubjectType.ALLOW_LIST, uuid.toString(), null, note);
            }
            return added;
        });
    }

    public CompletableFuture<Boolean> add(final InetAddress address, final Actor actor,
            final Instant at, final @Nullable String note) {
        final StoredOperator by = StoredOperator.of(actor.operator());
        return this.storage.writeRetryingConflicts(configuration -> {
            final byte[] hash = AddressRepository.upsert(configuration.dsl(), this.hasher,
                    address, at);
            final boolean added = configuration.dsl().insertInto(SakuraTables.ALLOWED_ADDRESSES)
                    .set(SakuraTables.ALLOWED_ADDRESSES.ADDRESS_HASH, hash)
                    .set(SakuraTables.ALLOWED_ADDRESSES.ADDED_BY_KIND, by.kind())
                    .set(SakuraTables.ALLOWED_ADDRESSES.ADDED_BY_UUID, by.uuid())
                    .set(SakuraTables.ALLOWED_ADDRESSES.ADDED_BY_NAME, by.name())
                    .set(SakuraTables.ALLOWED_ADDRESSES.ADDED_BY_SOURCE, actor.source())
                    .set(SakuraTables.ALLOWED_ADDRESSES.ADDED_AT, at)
                    .set(SakuraTables.ALLOWED_ADDRESSES.NOTE, note)
                    .onConflictDoNothing()
                    .execute() == 1;
            if (added) {
                // The subject is the address by its hash, never its text.
                AuditRepository.append(configuration.dsl(), at, actor, AuditAction.ALLOW,
                        SubjectType.ADDRESS_HASH, AddressRepository.hex(hash), null, note);
            }
            return added;
        });
    }

    public CompletableFuture<Boolean> remove(final UUID uuid, final Actor actor,
            final Instant at) {
        return this.storage.write(configuration -> {
            final boolean removed = configuration.dsl().deleteFrom(SakuraTables.ALLOWED_PLAYERS)
                    .where(SakuraTables.ALLOWED_PLAYERS.UUID.eq(uuid))
                    .execute() > 0;
            if (removed) {
                AuditRepository.append(configuration.dsl(), at, actor, AuditAction.DISALLOW,
                        SubjectType.ALLOW_LIST, uuid.toString(), null, null);
            }
            return removed;
        });
    }

    public CompletableFuture<Boolean> remove(final InetAddress address, final Actor actor,
            final Instant at) {
        final byte[] hash = this.hasher.hash(address);
        return this.storage.write(configuration -> {
            // The sb_addresses row stays; the orphan sweep removes it once nothing points at it.
            final boolean removed = configuration.dsl()
                    .deleteFrom(SakuraTables.ALLOWED_ADDRESSES)
                    .where(SakuraTables.ALLOWED_ADDRESSES.ADDRESS_HASH.eq(hash))
                    .execute() > 0;
            if (removed) {
                AuditRepository.append(configuration.dsl(), at, actor, AuditAction.DISALLOW,
                        SubjectType.ADDRESS_HASH, AddressRepository.hex(hash), null, null);
            }
            return removed;
        });
    }

}
