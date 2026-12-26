package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.records.SbVictimsRecord;
import net.serlith.sakurabans.core.storage.dbo.tables.SbVictims;
import org.jooq.DSLContext;
import org.jooq.Record;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public final class VictimRepository {

    private final StorageService storage;

    public VictimRepository(final StorageService storage) {
        this.storage = storage;
    }

    public CompletableFuture<Long> id(final Victim victim) {
        return this.storage.writeRetryingConflicts(
                configuration -> resolve(configuration.dsl(), victim));
    }

    public CompletableFuture<Optional<Long>> find(final Victim victim) {
        return this.storage.read(dsl -> lookup(dsl, victim));
    }

    public CompletableFuture<Optional<Victim>> byId(final long id) {
        final SbVictims victims = SakuraTables.VICTIMS;
        return this.storage.read(dsl -> dsl.selectFrom(victims)
                .where(victims.ID.eq(id))
                .fetchOptional()
                .map(VictimRepository::victim));
    }

    static long resolve(final DSLContext dsl, final Victim victim) {
        final StoredVictim stored = StoredVictim.of(victim);
        final Optional<Long> existing = lookup(dsl, stored);
        if (existing.isPresent()) {
            return existing.get();
        }
        final SbVictims victims = SakuraTables.VICTIMS;
        dsl.insertInto(victims)
                .set(victims.KIND, stored.kind())
                .set(victims.UUID, stored.uuid())
                .set(victims.ADDRESS, stored.address())
                .set(victims.PREFIX_LENGTH, stored.prefixLength())
                .onConflictDoNothing()
                .execute();
        return lookup(dsl, stored).orElseThrow(
                () -> new IllegalStateException("the victim row vanished: " + victim));
    }

    /**
     * The victim's row, created if needed, locked ({@code FOR UPDATE}) until the transaction
     * ends: applies of a ladder to one victim store their uses one after the other.
     */
    static long lock(final DSLContext dsl, final Victim victim) {
        final long id = resolve(dsl, victim);
        dsl.select(SakuraTables.VICTIMS.ID)
                .from(SakuraTables.VICTIMS)
                .where(SakuraTables.VICTIMS.ID.eq(id))
                .forUpdate()
                .fetchSingle();
        return id;
    }

    static Optional<Long> lookup(final DSLContext dsl, final Victim victim) {
        return lookup(dsl, StoredVictim.of(victim));
    }

    private static Optional<Long> lookup(final DSLContext dsl, final StoredVictim stored) {
        return dsl.select(SakuraTables.VICTIMS.ID)
                .from(SakuraTables.VICTIMS)
                .where(stored.matches(SakuraTables.VICTIMS))
                .fetchOptional(SakuraTables.VICTIMS.ID);
    }

    static Victim victim(final SbVictimsRecord row) {
        return StoredVictim.victim(row.kind(), row.uuid(), row.address(), row.prefixLength());
    }

    static Victim victim(final Record row) {
        return victim(row.into(SakuraTables.VICTIMS));
    }
}
