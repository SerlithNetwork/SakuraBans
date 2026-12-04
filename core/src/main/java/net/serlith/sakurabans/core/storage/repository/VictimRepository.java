package net.serlith.sakurabans.core.storage.repository;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.storage.dbo.records.SbVictimsRecord;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAddresses;
import net.serlith.sakurabans.core.storage.dbo.tables.SbVictims;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public final class VictimRepository {

    private final StorageService storage;
    private final AddressHasher hasher;

    public VictimRepository(final StorageService storage, final AddressHasher hasher) {
        this.storage = storage;
        this.hasher = hasher;
    }

    public CompletableFuture<Long> id(final Victim victim, final Instant at) {
        return this.storage.writeRetryingConflicts(
                configuration -> resolve(configuration.dsl(), this.hasher, victim, at));
    }

    public CompletableFuture<Optional<Long>> find(final Victim victim) {
        return this.storage.read(dsl -> lookup(dsl, this.hasher, victim));
    }

    public CompletableFuture<Optional<Victim>> byId(final long id) {
        final SbVictims victims = SakuraTables.VICTIMS;
        final SbAddresses address = addressOf();
        return this.storage.read(dsl -> dsl.select(victims.fields()).select(address.ADDRESS)
                .from(victims)
                .leftJoin(address).on(address.HASH.eq(victims.ADDRESS_HASH))
                .where(victims.ID.eq(id))
                .fetchOptional()
                .map(row -> victim(row.into(victims), row.get(address.ADDRESS))));
    }

    /**
     * The victim's row, created if needed. An address or composite victim also stores its
     * address in {@code sb_addresses} ({@link AddressRepository#upsert}), which gives a
     * redacted address back when it is named again.
     */
    static long resolve(final DSLContext dsl, final AddressHasher hasher, final Victim victim,
            final Instant at) {
        final StoredVictim stored = StoredVictim.of(victim, hasher);
        if (stored.address() != null) {
            AddressRepository.upsert(dsl, hasher, stored.address(), at);
        }
        final Optional<Long> existing = lookup(dsl, stored);
        if (existing.isPresent()) {
            return existing.get();
        }
        Preconditions.checkArgument(stored.address() != null
                        || stored.kind() == VictimKind.PLAYER
                        || stored.kind() == VictimKind.ADDRESS_RANGE,
                "an erased victim that doesn't exist can't be created: %s", victim);
        final SbVictims victims = SakuraTables.VICTIMS;
        dsl.insertInto(victims)
                .set(victims.KIND, stored.kind())
                .set(victims.UUID, stored.uuid())
                .set(victims.NETWORK, stored.network())
                .set(victims.PREFIX_LENGTH, stored.prefixLength())
                .set(victims.ADDRESS_HASH, stored.addressHash())
                .onConflictDoNothing()
                .execute();
        return lookup(dsl, stored).orElseThrow(
                () -> new IllegalStateException("the victim row vanished: " + victim));
    }

    /**
     * The victim's row, created if needed, locked ({@code FOR UPDATE}) until the transaction
     * ends: applies of a ladder to one victim store their uses one after the other.
     */
    static long lock(final DSLContext dsl, final AddressHasher hasher, final Victim victim,
            final Instant at) {
        final long id = resolve(dsl, hasher, victim, at);
        dsl.select(SakuraTables.VICTIMS.ID)
                .from(SakuraTables.VICTIMS)
                .where(SakuraTables.VICTIMS.ID.eq(id))
                .forUpdate()
                .fetchSingle();
        return id;
    }

    static Optional<Long> lookup(final DSLContext dsl, final AddressHasher hasher,
            final Victim victim) {
        return lookup(dsl, StoredVictim.of(victim, hasher));
    }

    private static Optional<Long> lookup(final DSLContext dsl, final StoredVictim stored) {
        return dsl.select(SakuraTables.VICTIMS.ID)
                .from(SakuraTables.VICTIMS)
                .where(stored.matches(SakuraTables.VICTIMS))
                .fetchOptional(SakuraTables.VICTIMS.ID);
    }

    /** {@code address}: the row's address from {@code sb_addresses}, null if absent. */
    static Victim victim(final SbVictimsRecord row, final @Nullable InetAddress address) {
        return StoredVictim.victim(row.kind(), row.uuid(), row.network(), row.prefixLength(),
                row.addressHash(), address);
    }

    static Victim victim(final Record row) {
        return victim(row.into(SakuraTables.VICTIMS), row.get(addressOf().ADDRESS));
    }

    /** {@code sb_addresses} joined on {@code sb_victims.address_hash}. */
    static SbAddresses addressOf() {
        return SakuraTables.ADDRESSES.as("sb_victim_address");
    }
}
