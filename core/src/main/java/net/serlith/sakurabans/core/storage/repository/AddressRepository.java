package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.KnownAddress;
import net.serlith.sakurabans.core.model.SakuraKnownAddress;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAddresses;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** {@code sb_addresses}: every single address once, under its keyed hash. */
public final class AddressRepository {

    private final StorageService storage;

    public AddressRepository(final StorageService storage) {
        this.storage = storage;
    }

    /**
     * Stores the address under its hash, in the caller's transaction, and returns the hash: a
     * new row with {@code first_seen = at}, or, for a row whose address was redacted, the
     * address again (a redaction isn't sticky). An existing row with its address is left as it
     * is, so a login writes nothing there.
     *
     * <p>One statement on every database ({@code ON CONFLICT DO UPDATE ... WHERE} or its
     * emulation). Two transactions inserting the same new address at once can still meet on the
     * primary key on H2 (and on MySQL as a deadlock): callers run in
     * {@code writeRetryingConflicts}, which repeats the transaction; the second time the row is
     * there.
     */
    static byte[] upsert(final DSLContext dsl, final AddressHasher hasher,
            final InetAddress address, final Instant at) {
        final InetAddress normalized = InetAddresses.normalize(address);
        final byte[] hash = hasher.hash(normalized);
        final SbAddresses a = SakuraTables.ADDRESSES;
        dsl.insertInto(a)
                .set(a.HASH, hash)
                .set(a.ADDRESS, normalized)
                .set(a.FIRST_SEEN, at)
                .onConflict(a.HASH)
                .doUpdate()
                .set(a.ADDRESS, normalized)
                .where(a.ADDRESS.isNull())
                .execute();
        return hash;
    }

    /** The plain text of the given hashes (hex) that have it, in one query. */
    static Map<String, InetAddress> plaintext(final DSLContext dsl,
            final Collection<String> hashes) {
        if (hashes.isEmpty()) {
            return Map.of();
        }
        final HexFormat hex = HexFormat.of();
        final List<byte[]> keys = hashes.stream().map(hex::parseHex).toList();
        final SbAddresses a = SakuraTables.ADDRESSES;
        final Map<String, InetAddress> found = new HashMap<>();
        dsl.select(a.HASH, a.ADDRESS).from(a)
                .where(a.HASH.in(keys)).and(a.ADDRESS.isNotNull())
                .fetch()
                .forEach(row -> found.put(hex(row.value1()), row.value2()));
        return found;
    }

    /**
     * Deletes up to {@code limit} rows nothing points at any more (after {@code /sb unlink},
     * an allow-list removal, an expunge) and first seen before {@code before}, and returns how
     * many it deleted.
     *
     * <p>The batch is selected first and then deleted with the same conditions checked again
     * (MySQL takes no {@code LIMIT} inside an {@code IN} subquery). A row that a transaction is
     * about to reference again is the one thing to avoid; see the grace period of the caller.
     * Should a login reference a row in the moment between the check and the delete, the
     * reference stays valid (everything matches by hash) and its address reads as redacted
     * until the address is seen again, when the upsert inserts the row again.
     */
    public CompletableFuture<Integer> sweep(final Instant before, final int limit) {
        return this.storage.write(configuration -> {
            final DSLContext dsl = configuration.dsl();
            final SbAddresses a = SakuraTables.ADDRESSES;
            final Condition orphan = a.FIRST_SEEN.lt(before).and(unreferenced(a.HASH));
            final List<byte[]> batch = dsl.select(a.HASH).from(a).where(orphan).limit(limit)
                    .fetch(a.HASH);
            return batch.isEmpty() ? 0
                    : dsl.deleteFrom(a).where(a.HASH.in(batch)).and(orphan).execute();
        });
    }

    /** Nothing references the hash: history, last address, victims, allow list, punishments. */
    static Condition unreferenced(final Field<byte[]> hash) {
        final var known = SakuraTables.PLAYER_ADDRESSES;
        final var players = SakuraTables.PLAYERS;
        final var victims = SakuraTables.VICTIMS;
        final var allowed = SakuraTables.ALLOWED_ADDRESSES;
        final var punishments = SakuraTables.PUNISHMENTS;
        return DSL.notExists(DSL.selectOne().from(known).where(known.ADDRESS_HASH.eq(hash)))
                .andNotExists(DSL.selectOne().from(players)
                        .where(players.LAST_ADDRESS_HASH.eq(hash)))
                // A range's hash is of its network and has no row; a player victim's is zeros.
                .andNotExists(DSL.selectOne().from(victims)
                        .where(victims.ADDRESS_HASH.eq(hash))
                        .and(victims.KIND.in(VictimKind.ADDRESS, VictimKind.COMPOSITE)))
                .andNotExists(DSL.selectOne().from(allowed)
                        .where(allowed.ADDRESS_HASH.eq(hash)))
                .andNotExists(DSL.selectOne().from(punishments)
                        .where(punishments.ISSUED_ADDRESS_HASH.eq(hash)));
    }

    static KnownAddress known(final byte[] hash, final @Nullable InetAddress address) {
        return new SakuraKnownAddress(hex(hash), address);
    }

    static String hex(final byte[] hash) {
        return HexFormat.of().formatHex(hash);
    }
}
