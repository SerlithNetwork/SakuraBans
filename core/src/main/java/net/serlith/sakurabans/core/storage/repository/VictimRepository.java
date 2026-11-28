package net.serlith.sakurabans.core.storage.repository;

import com.google.common.base.Preconditions;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.storage.dbo.records.SbVictimsRecord;
import net.serlith.sakurabans.core.storage.dbo.tables.SbVictims;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.jooq.DSLContext;
import org.jooq.Record2;

import java.net.InetAddress;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class VictimRepository {

    private final StorageService storage;
    private final AddressHasher hasher;

    public VictimRepository(final StorageService storage, final AddressHasher hasher) {
        this.storage = storage;
        this.hasher = hasher;
    }

    public CompletableFuture<Long> id(final Victim victim) {
        return this.storage.writeRetryingConflicts(
                configuration -> resolve(configuration.dsl(), this.hasher, victim));
    }

    public CompletableFuture<Optional<Long>> find(final Victim victim) {
        return this.storage.read(dsl -> lookup(dsl, this.hasher, victim));
    }

    public CompletableFuture<Optional<Victim>> byId(final long id) {
        return this.storage.read(dsl -> dsl.selectFrom(SakuraTables.VICTIMS)
                .where(SakuraTables.VICTIMS.ID.eq(id))
                .fetchOptional()
                .map(VictimRepository::victim));
    }

    static long resolve(final DSLContext dsl, final AddressHasher hasher, final Victim victim) {
        final StoredVictim stored = StoredVictim.of(victim, hasher);
        final SbVictims victims = SakuraTables.VICTIMS;
        final Record2<Long, byte[]> existing = dsl.select(victims.ID, victims.ADDRESS)
                .from(victims).where(stored.matches(victims)).fetchOne();
        if (existing != null) {
            if (existing.value2() == null && stored.address() != null) {
                // Naming the address again brings an erased row back.
                dsl.update(victims).set(victims.ADDRESS, stored.address())
                        .where(victims.ID.eq(existing.value1()))
                        .and(victims.ADDRESS.isNull())
                        .execute();
            }
            return existing.value1();
        }
        Preconditions.checkArgument(stored.address() != null,
                "an erased victim that doesn't exist can't be created: %s", victim);
        dsl.insertInto(victims)
                .set(victims.KIND, stored.kind())
                .set(victims.UUID, stored.uuid())
                .set(victims.ADDRESS, stored.address())
                .set(victims.PREFIX_LENGTH, stored.prefixLength())
                .set(victims.ADDRESS_HASH, stored.addressHash())
                .onConflictDoNothing()
                .execute();
        return lookup(dsl, hasher, victim).orElseThrow(
                () -> new IllegalStateException("the victim row vanished: " + victim));
    }

    // Erased rows whose address was seen again at a login get it back.
    static int restore(final DSLContext dsl, final AddressHasher hasher, final VictimKind kind,
            final UUID uuid, final InetAddress address) {
        final SbVictims victims = SakuraTables.VICTIMS;
        return dsl.update(victims)
                .set(victims.ADDRESS, InetAddresses.toBytes(InetAddresses.normalize(address)))
                .where(victims.KIND.eq(kind))
                .and(victims.UUID.eq(uuid))
                .and(victims.ADDRESS_HASH.eq(hasher.hash(address)))
                .and(victims.ADDRESS.isNull())
                .execute();
    }

    /**
     * The victim's row, created if needed, locked ({@code FOR UPDATE}) until the transaction
     * ends: applies of a ladder to one victim store their uses one after the other.
     */
    static long lock(final DSLContext dsl, final AddressHasher hasher, final Victim victim) {
        final long id = resolve(dsl, hasher, victim);
        dsl.select(SakuraTables.VICTIMS.ID)
                .from(SakuraTables.VICTIMS)
                .where(SakuraTables.VICTIMS.ID.eq(id))
                .forUpdate()
                .fetchSingle();
        return id;
    }

    static Optional<Long> lookup(final DSLContext dsl, final AddressHasher hasher,
            final Victim victim) {
        return dsl.select(SakuraTables.VICTIMS.ID)
                .from(SakuraTables.VICTIMS)
                .where(StoredVictim.of(victim, hasher).matches(SakuraTables.VICTIMS))
                .fetchOptional(SakuraTables.VICTIMS.ID);
    }

    static Victim victim(final SbVictimsRecord row) {
        return new StoredVictim(row.kind(), row.uuid(), row.address(), row.prefixLength(),
                row.addressHash()).victim();
    }
}
