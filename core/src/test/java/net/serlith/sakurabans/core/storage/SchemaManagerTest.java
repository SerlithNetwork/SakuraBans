package net.serlith.sakurabans.core.storage;

import net.serlith.sakurabans.api.model.Lengths;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.TestConfig;
import net.serlith.sakurabans.core.storage.dbo.*;
import net.serlith.sakurabans.core.storage.dbo.records.SbPunishmentsRecord;
import net.serlith.sakurabans.core.util.InetAddresses;
import net.serlith.sakurabans.core.util.ReleaseChannel;
import net.serlith.sakurabans.core.util.Uuids;
import org.assertj.core.api.Assertions;
import org.jooq.DSLContext;
import org.jooq.exception.DataAccessException;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The storage service already prepared the schema once when each test starts. */
class SchemaManagerTest extends DatabaseTest {

    private final SchemaManager manager = new SchemaManager(this.log.logger(), ReleaseChannel.DEV);

    @Test
    void createsEveryTableIndexAndTheGlobalScope() {
        for (final SbTable<?> table : SakuraTables.all()) {
            Assertions.assertThat(this.count(table)).as(table.getName())
                    .isNotNegative();
        }
        final Optional<Integer> version = this.read(this.manager::version);
        Assertions.assertThat(version).contains(SakuraTables.SCHEMA_VERSION);
        Assertions.assertThat(this.count(SakuraTables.SCOPES,
                SakuraTables.SCOPES.KIND.eq(ScopeKind.GLOBAL))).isOne();
    }

    @Test
    void preparingAgainChangesNothing() {
        this.read(dsl -> {
            this.manager.prepare(dsl, this.schema().orElse(null));
            return null;
        });

        Assertions.assertThat(this.count(SakuraTables.SCOPES)).isOne();
        // schema_version, created_with and the address hash key's fingerprint.
        Assertions.assertThat(this.count(SakuraTables.META)).isEqualTo(3);
        Assertions.assertThat(this.log.entries("info").stream().map(RecordingLogger.Entry::format)
                .filter(line -> line.startsWith("Created the database schema"))).hasSize(1);
    }

    @Test
    void serversStartingTogetherOnAnEmptyDatabaseAllSucceed() throws Exception {
        // The lock is the database server's; H2 is one server's file.
        Assumptions.assumeFalse(this.onH2());
        final String storageYaml = this.database().freshStorageYaml().orElseThrow();
        final int servers = 6;
        final List<StorageService> starting = new ArrayList<>();
        for (int i = 0; i < servers; i++) {
            final Path files = this.dir.resolve("server" + i);
            Files.createDirectories(files);
            Files.writeString(files.resolve("storage.yml"), storageYaml);
            starting.add(new StorageService(files, TestConfig.load(files, "", this.log),
                    new SchemaManager(this.log.logger(), ReleaseChannel.current()),
                    new AddressHasher(), this.executors, this.log.logger()));
        }
        final CountDownLatch together = new CountDownLatch(1);
        final List<CompletableFuture<Void>> started = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(servers)) {
            for (final StorageService server : starting) {
                started.add(CompletableFuture.runAsync(() -> {
                    try {
                        together.await();
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    server.start();
                }, threads));
            }
            together.countDown();
            try {
                for (final CompletableFuture<Void> start : started) {
                    Assertions.assertThatCode(start::join).doesNotThrowAnyException();
                }
                final StorageService any = starting.getFirst();
                Assertions.assertThat(any.read(this.manager::version).join())
                        .contains(SakuraTables.SCHEMA_VERSION);
                Assertions.assertThat(any.read(dsl -> dsl.fetchCount(SakuraTables.SCOPES)).join())
                        .isOne();
                Assertions.assertThat(any.read(dsl -> dsl.fetchCount(SakuraTables.META)).join())
                        .isEqualTo(3);
            } finally {
                CompletableFuture.allOf(started.toArray(CompletableFuture[]::new))
                        .exceptionally(failure -> null).join();
                starting.forEach(StorageService::stop);
            }
        }
    }

    @Test
    void createsTheIndexes() {
        final List<String> indexes = this.read(dsl -> dsl.meta().getIndexes().stream()
                .map(index -> index.getName().toLowerCase(Locale.ROOT)).toList());
        Assertions.assertThat(indexes).contains("sb_punishments_victim_ix",
                "sb_active_punishments_expiry_ix");
    }

    @Test
    void refusesDatabasesOfNewerVersions() {
        final int newer = SakuraTables.SCHEMA_VERSION + 1;
        this.read(dsl -> dsl.update(SakuraTables.META)
                .set(SakuraTables.META.V, Integer.toString(newer))
                .where(SakuraTables.META.K.eq(SchemaManager.VERSION_KEY)).execute());

        Assertions.assertThatThrownBy(() -> this.read(dsl -> {
            this.manager.prepare(dsl, this.schema().orElse(null));
            return null;
        })).hasCauseInstanceOf(StorageException.class)
                .hasMessageContaining("schema version " + newer);
        final Optional<Integer> version = this.read(this.manager::version);
        Assertions.assertThat(version).as("left as it was").contains(newer);
    }

    @Test
    void buildsBeforeTheBetasRefuseDatabasesOfOlderVersions() {
        this.read(dsl -> dsl.update(SakuraTables.META).set(SakuraTables.META.V, "0")
                .where(SakuraTables.META.K.eq(SchemaManager.VERSION_KEY))
                .execute());

        Assertions.assertThatThrownBy(() -> this.read(dsl -> {
            this.manager.prepare(dsl, this.schema().orElse(null));
            return null;
        })).hasCauseInstanceOf(StorageException.class)
                .hasMessageContaining("schema version 0").hasMessageContaining("dev builds");
        final Optional<Integer> version = this.read(this.manager::version);
        Assertions.assertThat(version).as("left as it was").contains(0);
    }

    @Test
    void betasAndLaterUpdateDatabasesOfOlderVersions() {
        this.read(dsl -> dsl.update(SakuraTables.META).set(SakuraTables.META.V, "0")
                .where(SakuraTables.META.K.eq(SchemaManager.VERSION_KEY))
                .execute());
        final SchemaManager beta = new SchemaManager(this.log.logger(), ReleaseChannel.BETA);

        // It reaches the updater, which has no updates yet.
        Assertions.assertThatThrownBy(() -> this.read(dsl -> {
            beta.prepare(dsl, this.schema().orElse(null));
            return null;
        })).hasMessageContaining("No update from database schema version 0");
    }

    @Test
    void theDatabaseEnforcesVictimShapes() throws Exception {
        final byte[] v4 = InetAddresses.toBytes(InetAddress.getByName("203.0.113.0"));
        final byte[] v6 = InetAddresses.toBytes(InetAddress.getByName("2001:db8::"));
        final byte[] none = new byte[AddressHasher.LENGTH];
        final byte[] hash = this.hasher.hash(InetAddress.getByName("198.51.100.9"));

        // Players, addresses and composites: no network, prefix 0; a range: its network.
        this.read(dsl -> insertVictim(dsl, VictimKind.PLAYER, UUID.randomUUID(), null, 0, none));
        this.read(dsl -> insertVictim(dsl, VictimKind.ADDRESS, Uuids.ZERO, null, 0, hash));
        this.read(dsl -> insertVictim(dsl, VictimKind.COMPOSITE, UUID.randomUUID(), null, 0,
                hash));
        this.read(dsl -> insertVictim(dsl, VictimKind.ADDRESS_RANGE, Uuids.ZERO, v4, 24,
                this.hasher.hash(InetAddresses.fromBytes(v4))));
        this.read(dsl -> insertVictim(dsl, VictimKind.ADDRESS_RANGE, Uuids.ZERO, v6, 32,
                this.hasher.hash(InetAddresses.fromBytes(v6))));

        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertVictim(dsl, VictimKind.PLAYER,
                UUID.randomUUID(), v4, 0, none))).as("a player has no network")
                .hasCauseInstanceOf(DataAccessException.class);
        final byte[] other = this.hasher.hash(InetAddress.getByName("198.51.100.10"));
        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertVictim(dsl,
                VictimKind.ADDRESS, Uuids.ZERO, v4, 0, other))).as("nor an address")
                .hasCauseInstanceOf(DataAccessException.class);
        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertVictim(dsl,
                VictimKind.COMPOSITE, UUID.randomUUID(), null, 32, hash))).as("prefix 0")
                .hasCauseInstanceOf(DataAccessException.class);
        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertVictim(dsl,
                VictimKind.ADDRESS_RANGE, Uuids.ZERO, v4, 33, hash))).as("prefix too long")
                .hasCauseInstanceOf(DataAccessException.class);
        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertVictim(dsl,
                VictimKind.ADDRESS_RANGE, Uuids.ZERO, null, 24, hash))).as("a range's network")
                .hasCauseInstanceOf(DataAccessException.class);
        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertVictim(dsl, VictimKind.ADDRESS,
                Uuids.ZERO, null, 0, hash))).as("victims are unique")
                .hasCauseInstanceOf(DataAccessException.class);
        // Ranges are told apart by their prefix.
        this.read(dsl -> insertVictim(dsl, VictimKind.ADDRESS_RANGE, Uuids.ZERO, v4, 16,
                this.hasher.hash(InetAddresses.fromBytes(v4))));
    }

    @Test
    void theDatabaseEnforcesAddressShapes() throws Exception {
        final InetAddress v4 = InetAddress.getByName("203.0.113.7");
        final InetAddress v6 = InetAddress.getByName("2001:db8::7");

        this.read(dsl -> insertAddress(dsl, this.hasher.hash(v4), InetAddresses.toBytes(v4)));
        this.read(dsl -> insertAddress(dsl, this.hasher.hash(v6), InetAddresses.toBytes(v6)));
        // Redacted: the hash without its address.
        this.read(dsl -> insertAddress(dsl, new byte[AddressHasher.LENGTH], null));

        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertAddress(dsl,
                this.hasher.hash(v4), null))).as("one row per hash")
                .hasCauseInstanceOf(DataAccessException.class);
        final byte[] other = this.hasher.hash(InetAddress.getByName("203.0.113.8"));
        Assertions.assertThatThrownBy(() -> this.read(dsl -> insertAddress(dsl,
                other, new byte[5])))
                .as("4 or 16 bytes").hasCauseInstanceOf(DataAccessException.class);
    }

    private static int insertAddress(final DSLContext dsl, final byte[] hash,
            final byte @Nullable [] address) {
        return dsl.insertInto(SakuraTables.ADDRESSES)
                .set(SakuraTables.ADDRESSES.HASH, hash)
                .set(DSL.field(SakuraTables.ADDRESSES.ADDRESS.getQualifiedName(),
                        SbTypes.varbinary(16)), address)
                .set(SakuraTables.ADDRESSES.FIRST_SEEN, Instant.ofEpochMilli(1000))
                .execute();
    }

    @Test
    void reasonsHoldTheirFullLength() {
        final long victim = this.read(dsl -> insertVictim(dsl, VictimKind.PLAYER,
                UUID.randomUUID(), null, 0, new byte[AddressHasher.LENGTH]));
        final int global = this.read(dsl -> dsl.select(SakuraTables.SCOPES.ID)
                .from(SakuraTables.SCOPES).fetchSingle(SakuraTables.SCOPES.ID));
        final long id = this.read(dsl -> insertPunishment(dsl, PunishmentType.BAN, victim,
                global));
        // Multi-byte text, so a byte-counted column would be too short.
        final String reason = "é".repeat(Lengths.MAX_REASON);

        this.read(dsl -> dsl.update(SakuraTables.PUNISHMENTS)
                .set(SakuraTables.PUNISHMENTS.REASON, reason)
                .set(SakuraTables.PUNISHMENTS.REVOKE_REASON, reason)
                .set(SakuraTables.PUNISHMENTS.VOID_REASON, reason)
                .where(SakuraTables.PUNISHMENTS.ID.eq(id)).execute());

        final SbPunishmentsRecord row = this.read(dsl -> dsl.selectFrom(SakuraTables.PUNISHMENTS)
                .where(SakuraTables.PUNISHMENTS.ID.eq(id)).fetchSingle());
        Assertions.assertThat(row.reason()).isEqualTo(reason);
        Assertions.assertThat(row.revokeReason()).isEqualTo(reason);
        Assertions.assertThat(row.voidReason()).isEqualTo(reason);
    }

    @Test
    void oneActiveBanPerVictimAndScopeButWarnsStack() {
        final long victim = this.read(dsl -> insertVictim(dsl, VictimKind.PLAYER,
                UUID.randomUUID(), null, 0, new byte[AddressHasher.LENGTH]));
        final int global = this.read(dsl -> dsl.select(SakuraTables.SCOPES.ID)
                .from(SakuraTables.SCOPES).fetchSingle(SakuraTables.SCOPES.ID));

        this.read(dsl -> activate(dsl,
                insertPunishment(dsl, PunishmentType.WARN, victim, global), true));
        this.read(dsl -> activate(dsl,
                insertPunishment(dsl, PunishmentType.WARN, victim, global), true));
        this.read(dsl -> activate(dsl,
                insertPunishment(dsl, PunishmentType.BAN, victim, global), false));
        final long secondBan =
                this.read(dsl -> insertPunishment(dsl, PunishmentType.BAN, victim, global));

        Assertions.assertThatThrownBy(() -> this.read(dsl -> activate(dsl, secondBan, false)))
                .hasCauseInstanceOf(DataAccessException.class);
        Assertions.assertThat(this.count(SakuraTables.ACTIVE_PUNISHMENTS))
                .isEqualTo(3);

        this.read(dsl -> dsl.deleteFrom(SakuraTables.PUNISHMENTS).execute());
        Assertions.assertThat(this.count(SakuraTables.ACTIVE_PUNISHMENTS))
                .as("cascade").isZero();
    }

    private static long insertVictim(final DSLContext dsl, final VictimKind kind,
            final UUID uuid, final byte @Nullable [] network, final int prefixLength,
            final byte[] hash) {
        return dsl.insertInto(SakuraTables.VICTIMS)
                .set(SakuraTables.VICTIMS.KIND, kind)
                .set(SakuraTables.VICTIMS.UUID, uuid)
                .set(SakuraTables.VICTIMS.NETWORK, network)
                .set(SakuraTables.VICTIMS.PREFIX_LENGTH, (short) prefixLength)
                .set(SakuraTables.VICTIMS.ADDRESS_HASH, hash)
                .returningResult(SakuraTables.VICTIMS.ID)
                .fetchSingle()
                .value1();
    }

    private static long insertPunishment(final DSLContext dsl, final PunishmentType type,
            final long victim, final int scope) {
        return dsl.insertInto(SakuraTables.PUNISHMENTS)
                .set(SakuraTables.PUNISHMENTS.TYPE, type)
                .set(SakuraTables.PUNISHMENTS.SHADOW, false)
                .set(SakuraTables.PUNISHMENTS.VICTIM_ID, victim)
                .set(SakuraTables.PUNISHMENTS.SCOPE_ID, scope)
                .set(SakuraTables.PUNISHMENTS.REASON, "")
                .set(SakuraTables.PUNISHMENTS.OPERATOR_KIND, OperatorKind.CONSOLE)
                .set(SakuraTables.PUNISHMENTS.OPERATOR_NAME, "Console")
                .set(SakuraTables.PUNISHMENTS.SOURCE, "console")
                .set(SakuraTables.PUNISHMENTS.CREATED_AT, Instant.ofEpochMilli(1000))
                .set(SakuraTables.PUNISHMENTS.ACKNOWLEDGED, false)
                .returningResult(SakuraTables.PUNISHMENTS.ID)
                .fetchSingle()
                .value1();
    }

    private static int activate(final DSLContext dsl, final long punishment,
            final boolean stacks) {
        final SbPunishmentsRecord row = dsl.selectFrom(SakuraTables.PUNISHMENTS)
                .where(SakuraTables.PUNISHMENTS.ID.eq(punishment)).fetchSingle();
        return dsl.insertInto(SakuraTables.ACTIVE_PUNISHMENTS)
                .set(SakuraTables.ACTIVE_PUNISHMENTS.PUNISHMENT_ID, punishment)
                .set(SakuraTables.ACTIVE_PUNISHMENTS.TYPE, row.type())
                .set(SakuraTables.ACTIVE_PUNISHMENTS.VICTIM_ID, row.victimId())
                .set(SakuraTables.ACTIVE_PUNISHMENTS.SCOPE_ID, row.scopeId())
                .set(SakuraTables.ACTIVE_PUNISHMENTS.EXCLUSIVITY_SLOT, stacks ? punishment : 0L)
                .execute();
    }
}
