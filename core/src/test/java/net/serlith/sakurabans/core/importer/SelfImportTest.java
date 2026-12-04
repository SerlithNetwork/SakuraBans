package net.serlith.sakurabans.core.importer;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.TestConfig;
import net.serlith.sakurabans.core.model.AuditAction;
import net.serlith.sakurabans.core.model.ImportedPlayer;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.model.TemplateKind;
import net.serlith.sakurabans.core.storage.AddressHasher;
import net.serlith.sakurabans.core.storage.DisplayIdCodec;
import net.serlith.sakurabans.core.storage.SchemaManager;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.storage.dbo.OperatorKind;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.storage.dbo.tables.SbAuditLog;
import net.serlith.sakurabans.core.storage.repository.*;
import net.serlith.sakurabans.core.util.ReleaseChannel;
import org.assertj.core.api.Assertions;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** {@code /sb import self}: another SakuraBans database (H2) into this empty one. */
class SelfImportTest extends ImportTest {

    private static final String SECRET = "ab".repeat(32);

    private Instant ago(final Duration duration) {
        return this.now.get().minus(duration);
    }

    private NewPunishment punishment(final PunishmentType type, final Scope scope,
            final String externalId) {
        return new NewPunishment(type, false, PlayerVictim.of(STEVE), scope,
                "reason " + externalId, MODERATOR, this.ago(Duration.ofDays(2)), null, null,
                Visibility.NORMAL, null, null, List.of(), "old:" + externalId);
    }

    /** Sets up the other database in its own H2 file and points {@code self} at it. */
    private void source(final Consumer<StorageService> fill) throws Exception {
        this.source(this.config.storage().addressHashKey(), (source, hasher) ->
                fill.accept(source));
    }

    /** {@code key}: the source installation's {@code address-hash-key}. */
    private void source(final String key, final BiConsumer<StorageService, AddressHasher> fill)
            throws Exception {
        final Path old = this.dir.resolve("old");
        Files.createDirectories(old);
        Files.writeString(old.resolve("storage.yml"), "address-hash-key: '" + key + "'\n");
        final AddressHasher hasher = new AddressHasher();
        final StorageService source = new StorageService(old,
                TestConfig.load(old, "", this.log),
                new SchemaManager(this.log.logger(), ReleaseChannel.current()), hasher,
                this.executors, this.log.logger());
        source.start();
        try {
            new TemplateRepository(source, hasher, AltPolicy.NONE).create(TemplateBuilder.of(
                            "lifesteal", TemplateKind.IPBAN)
                    .scope(CategoryScope.of("lifesteal"))
                    .reason("Out of hearts")
                    .build(), CONSOLE, this.ago(Duration.ofDays(8))).join();
            new TemplateRepository(source, hasher, AltPolicy.NONE).create(TemplateBuilder.preset(
                            "loud", PunishmentType.BAN).reason("Loud").silent(false).build(),
                    CONSOLE, this.ago(Duration.ofDays(8))).join();
            new ImportRepository(source, hasher).write(List.of(
                            ImportedPlayer.named(STEVE, "Steve", this.ago(Duration.ofDays(5))),
                            ImportedPlayer.at(STEVE, this.home, this.ago(Duration.ofDays(5)))),
                    List.of(new ImportRow(this.punishment(PunishmentType.BAN,
                                    GlobalScope.INSTANCE, "1"), null, null, null, null),
                            new ImportRow(this.punishment(PunishmentType.BAN,
                                    ServerScope.of("survival"), "2"), null, null, null, null),
                            new ImportRow(this.punishment(PunishmentType.MUTE,
                                    GlobalScope.INSTANCE, "3"), EndKind.REVOKED,
                                    this.ago(Duration.ofDays(1)), PlayerOperator.of(MOD, "Mod"),
                                    "appeal")),
                    this.now.get()).join();
            new AllowListRepository(source, hasher).add(ALEX, CONSOLE, this.ago(Duration.ofDays(3)),
                    "trusted").join();
            new MetaRepository(source).put("display_id_secret", SECRET).join();
            // A gap in the ids, which the copy must keep.
            source.write(configuration -> {
                final long first = configuration.dsl().select(DSL.min(SakuraTables.PUNISHMENTS.ID))
                        .from(SakuraTables.PUNISHMENTS).fetchSingle().value1();
                configuration.dsl().deleteFrom(SakuraTables.ACTIVE_PUNISHMENTS)
                        .where(SakuraTables.ACTIVE_PUNISHMENTS.PUNISHMENT_ID.eq(first))
                        .execute();
                return configuration.dsl().deleteFrom(SakuraTables.PUNISHMENTS)
                        .where(SakuraTables.PUNISHMENTS.ID.eq(first)).execute();
            }).join();
            final PunishmentRepository punishments =
                    new PunishmentRepository(source, hasher,
                            new PunishmentMapper(Long::toString));
            for (final long id : List.of(2L, 3L)) {
                punishments.evidence(id, EvidenceRef.of("https://example.com/" + id), true,
                        CONSOLE, this.ago(Duration.ofDays(1))).join();
            }
            fill.accept(source, hasher);
        } finally {
            source.stop();
        }
        this.section("self", "  jdbc-url: 'jdbc:h2:file:" + old.resolve("sakurabans")
                + "'\n  username: sa\n  password: ''\n  table-prefix: sb_\n");
    }

    private List<Long> punishmentIds() {
        return this.read(dsl -> dsl.select(SakuraTables.PUNISHMENTS.ID)
                .from(SakuraTables.PUNISHMENTS).orderBy(SakuraTables.PUNISHMENTS.ID)
                .fetch(SakuraTables.PUNISHMENTS.ID));
    }

    @Test
    void everyTableIsCopiedWithItsIdsAndNewRowsComeAfterThem() throws Exception {
        this.source(source -> { });

        final ImportReport report = this.importFrom("self");

        Assertions.assertThat(report.imported()).isEqualTo(2);
        Assertions.assertThat(report.players()).isEqualTo(1);
        Assertions.assertThat(report.tables()).containsEntry("punishments", 2L)
                .containsEntry("allowed_players", 1L).containsEntry("templates", 2L);
        Assertions.assertThat(this.punishmentIds()).containsExactly(2L, 3L);
        Assertions.assertThat(this.count(SakuraTables.ACTIVE_PUNISHMENTS)).isEqualTo(1);
        Assertions.assertThat(this.count(SakuraTables.PUNISHMENT_EVIDENCE)).isEqualTo(2);
        Assertions.assertThat(this.count(SakuraTables.PLAYER_ADDRESSES)).isEqualTo(1);
        Assertions.assertThat(this.count(SakuraTables.SCOPES,
                SakuraTables.SCOPES.VALUE.eq("survival"))).isEqualTo(1);
        Assertions.assertThat(this.templates.template("lifesteal")).hasValueSatisfying(
                template -> {
                    Assertions.assertThat(TemplateKind.of(template))
                            .isEqualTo(TemplateKind.IPBAN);
                    Assertions.assertThat(template.scope())
                            .contains(CategoryScope.of("lifesteal"));
                    Assertions.assertThat(template.silent()).as("never set").isEmpty();
                });
        Assertions.assertThat(this.templates.template("loud")).hasValueSatisfying(
                template -> Assertions.assertThat(template.silent()).contains(false));
        Assertions.assertThat(this.allowList.isAllowed(ALEX)).isTrue();
        final DisplayIdCodec expected = new DisplayIdCodec(new MetaRepository(this.storage),
                this.config);
        expected.secret(HexFormat.of().parseHex(SECRET));
        Assertions.assertThat(this.displayIds.display(2)).isEqualTo(expected.display(2));

        new ImportRepository(this.storage, this.hasher).write(List.of(), List.of(new ImportRow(
                this.punishment(PunishmentType.WARN, GlobalScope.INSTANCE, "4"), null,
                null, null, null)), this.now.get()).join();
        Assertions.assertThat(this.punishmentIds()).containsExactly(2L, 3L, 4L);

        Assertions.assertThat(this.outcome("self", false))
                .isInstanceOfSatisfying(ImportOutcome.Refused.class, refused ->
                        Assertions.assertThat(refused.problem())
                                .isEqualTo(ImportOutcome.Problem.TARGET_NOT_EMPTY));
    }

    private byte[] victimHash(final VictimKind kind) {
        return this.storage.read(dsl -> dsl.select(SakuraTables.VICTIMS.ADDRESS_HASH)
                .from(SakuraTables.VICTIMS).where(SakuraTables.VICTIMS.KIND.eq(kind))
                .fetchSingle(SakuraTables.VICTIMS.ADDRESS_HASH)).join();
    }

    private byte[] addressRecordHash() {
        return this.storage.read(dsl -> dsl.select(SakuraTables.PLAYER_ADDRESSES.ADDRESS_HASH)
                .from(SakuraTables.PLAYER_ADDRESSES)
                .fetchSingle(SakuraTables.PLAYER_ADDRESSES.ADDRESS_HASH)).join();
    }

    @Test
    void theSameKeyCopiesHashesUnchanged() throws Exception {
        this.source(source -> { });

        this.importFrom("self");

        Assertions.assertThat(this.addressRecordHash()).isEqualTo(this.hasher.hash(this.home));
        Assertions.assertThat(this.log.entries("warn")).extracting(RecordingLogger.Entry::format)
                .noneMatch(text -> text.contains("address-hash-key"));
    }

    @Test
    void anotherKeysAddressesAreHashedAgainAndErasedOnesKeepTheirHash() throws Exception {
        final String key = "the-source-installations-own-key-0123456789";
        final InetAddress banned = InetAddress.getByName("198.51.100.20");
        final InetAddress erased = InetAddress.getByName("198.51.100.21");
        final byte[] oldErasedHash = AddressHasher.keyed(key).hash(erased);
        this.source(key, (source, hasher) -> {
            final ImportRepository imports = new ImportRepository(source, hasher);
            imports.write(List.of(), List.of(
                    new ImportRow(new NewPunishment(PunishmentType.BAN, false,
                            AddressVictim.of(banned), GlobalScope.INSTANCE, "address",
                            MODERATOR, this.ago(Duration.ofDays(2)), null, null,
                            Visibility.NORMAL, null, null, List.of(), "old:a"),
                            null, null, null, null),
                    new ImportRow(new NewPunishment(PunishmentType.BAN, false,
                            CompositeVictim.of(ALEX, erased), GlobalScope.INSTANCE, "erased",
                            MODERATOR, this.ago(Duration.ofDays(2)), null, null,
                            Visibility.NORMAL, null, null, List.of(), "old:e"),
                            null, null, null, null),
                    new ImportRow(new NewPunishment(PunishmentType.WARN, false,
                            PlayerVictim.of(STEVE), GlobalScope.INSTANCE, "issued",
                            MODERATOR, this.ago(Duration.ofDays(2)), null, null,
                            Visibility.NORMAL, null, null, List.of(), "old:i", null, this.home),
                            null, null, null, null)), this.now.get()).join();
            new AllowListRepository(source, hasher).add(banned, CONSOLE,
                    this.ago(Duration.ofDays(1)), null).join();
            source.write(configuration -> {
                // Erased: the address is redacted, its hash stays.
                configuration.dsl().update(SakuraTables.ADDRESSES)
                        .setNull(SakuraTables.ADDRESSES.ADDRESS)
                        .where(SakuraTables.ADDRESSES.HASH.eq(oldErasedHash))
                        .execute();
                final SbAuditLog log = SakuraTables.AUDIT_LOG;
                configuration.dsl().insertInto(log)
                        .set(log.AT, this.now.get())
                        .set(log.ACTOR_KIND, OperatorKind.CONSOLE)
                        .set(log.ACTOR_NAME, "Console")
                        .set(log.SOURCE, "test")
                        .set(log.ACTION, AuditAction.CREATE)
                        .set(log.SUBJECT_TYPE, SubjectType.PUNISHMENT)
                        .set(log.SUBJECT_ID, "1")
                        .set(log.NEW_VALUE, "BAN " + AuditValues.victim(hasher,
                                AddressVictim.of(banned)) + " global permanent; "
                                + AuditValues.victim(hasher, CompositeVictim.of(ALEX, erased)))
                        .execute();
                return configuration.dsl().insertInto(log)
                        .set(log.AT, this.now.get())
                        .set(log.ACTOR_KIND, OperatorKind.CONSOLE)
                        .set(log.ACTOR_NAME, "Console")
                        .set(log.SOURCE, "test")
                        .set(log.ACTION, AuditAction.APPLY)
                        .set(log.SUBJECT_TYPE, SubjectType.ADDRESS_HASH)
                        .set(log.SUBJECT_ID, hasher.hex(banned))
                        .execute();
            }).join();
        });

        this.importFrom("self");

        final byte[] addressVictim = this.victimHash(VictimKind.ADDRESS);
        Assertions.assertThat(addressVictim).isEqualTo(this.hasher.hash(banned));
        final byte[] erasedVictim = this.victimHash(VictimKind.COMPOSITE);
        Assertions.assertThat(erasedVictim).isEqualTo(oldErasedHash);
        Assertions.assertThat(this.addressRecordHash()).isEqualTo(this.hasher.hash(this.home));
        // Every other column that holds a hash went through the same map.
        final byte[] last = this.read(dsl -> dsl.select(SakuraTables.PLAYERS.LAST_ADDRESS_HASH)
                .from(SakuraTables.PLAYERS)
                .fetchSingle(SakuraTables.PLAYERS.LAST_ADDRESS_HASH));
        Assertions.assertThat(last).isEqualTo(this.hasher.hash(this.home));
        final byte[] issued = this.read(dsl -> dsl
                .select(SakuraTables.PUNISHMENTS.ISSUED_ADDRESS_HASH)
                .from(SakuraTables.PUNISHMENTS)
                .where(SakuraTables.PUNISHMENTS.EXTERNAL_ID.eq("old:i"))
                .fetchSingle(SakuraTables.PUNISHMENTS.ISSUED_ADDRESS_HASH));
        Assertions.assertThat(issued).isEqualTo(this.hasher.hash(this.home));
        Assertions.assertThat(this.allowList.isAllowed(banned)).isTrue();
        final List<byte[]> redacted = this.read(dsl -> dsl.select(SakuraTables.ADDRESSES.HASH)
                .from(SakuraTables.ADDRESSES).where(SakuraTables.ADDRESSES.ADDRESS.isNull())
                .fetch(SakuraTables.ADDRESSES.HASH));
        Assertions.assertThat(redacted).singleElement().isEqualTo(oldErasedHash);
        final List<String> subjects = this.read(dsl -> dsl
                .select(SakuraTables.AUDIT_LOG.SUBJECT_ID)
                .from(SakuraTables.AUDIT_LOG)
                .where(SakuraTables.AUDIT_LOG.SUBJECT_TYPE.eq(SubjectType.ADDRESS_HASH))
                .fetch(SakuraTables.AUDIT_LOG.SUBJECT_ID));
        // The ladder use and the allow-list entry.
        Assertions.assertThat(subjects).hasSize(2).containsOnly(this.hasher.hex(banned));
        // Address tokens inside audit values go through the map too; an erased one keeps its hash.
        final List<String> newValues = this.read(dsl -> dsl
                .select(SakuraTables.AUDIT_LOG.NEW_VALUE)
                .from(SakuraTables.AUDIT_LOG)
                .where(SakuraTables.AUDIT_LOG.NEW_VALUE.isNotNull())
                .fetch(SakuraTables.AUDIT_LOG.NEW_VALUE));
        final String values = String.join("\n", newValues);
        Assertions.assertThat(values)
                .contains("BAN addr:" + this.hasher.hex(banned) + " ")
                .contains(ALEX + "@addr:" + HexFormat.of().formatHex(oldErasedHash))
                .doesNotContain(AddressHasher.keyed(key).hex(banned));
        Assertions.assertThat(this.log.entries("warn")).extracting(RecordingLogger.Entry::format)
                .anyMatch(text -> text.contains("another address-hash-key")
                        && text.contains("1 erased"))
                .noneMatch(text -> text.contains(key));
    }

    @Test
    void dryRunsCountAndCopyNothing() throws Exception {
        this.source(source -> { });

        final ImportReport report = this.importFrom("self", true);

        Assertions.assertThat(report.dryRun()).isTrue();
        Assertions.assertThat(report.tables()).containsEntry("punishments", 2L);
        Assertions.assertThat(this.count(SakuraTables.PUNISHMENTS)).isZero();
        Assertions.assertThat(this.jobs().survey("self").join())
                .isInstanceOfSatisfying(ImportOutcome.Surveyed.class, surveyed ->
                        Assertions.assertThat(surveyed.rows()).containsEntry("players", 1L));
    }

    @Test
    void anotherSchemaVersionIsRefused() throws Exception {
        this.source(source -> new MetaRepository(source).put("schema_version", "99").join());

        Assertions.assertThat(this.outcome("self", false)).isEqualTo(new ImportOutcome.Refused(
                ImportOutcome.Problem.OTHER_VERSION, "99"));
        Assertions.assertThat(this.count(SakuraTables.PUNISHMENTS)).isZero();
    }

    @Test
    void targetsWithDataAndSourcesWithoutTablesAreRefused() throws Exception {
        this.source(source -> { });
        this.players.recordConnection(ALEX, "Alex", this.now.get(), null, null).join();

        Assertions.assertThat(this.outcome("self", false)).isEqualTo(new ImportOutcome.Refused(
                ImportOutcome.Problem.TARGET_NOT_EMPTY, "players, player_names"));

        this.section("self", "  jdbc-url: 'jdbc:h2:file:" + this.dir.resolve("old")
                .resolve("sakurabans") + "'\n  username: sa\n  password: ''\n"
                + "  table-prefix: other_\n");
        Assertions.assertThat(this.outcome("self", false)).isEqualTo(new ImportOutcome.Refused(
                ImportOutcome.Problem.NOT_SAKURABANS, "other_"));
    }
}
