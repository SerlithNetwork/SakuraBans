package net.serlith.sakurabans.core.data;

import net.serlith.sakurabans.api.data.EraseResult;
import net.serlith.sakurabans.api.data.PlayerDataExport;
import net.serlith.sakurabans.api.data.PlayerDataResult;
import net.serlith.sakurabans.api.event.PlayerDataErasedEvent;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.*;
import net.serlith.sakurabans.api.validation.ValidationException;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.enforce.LoginDecision;
import net.serlith.sakurabans.core.model.AuditAction;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.model.SubjectType;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.storage.dbo.OperatorKind;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.VictimKind;
import net.serlith.sakurabans.core.sync.SyncPacket;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.net.InetAddress;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Exporting and erasing a player's data. */
class PlayerDataTest extends ServiceTest {

    private static final Actor STEVE_STAFF = Actor.of(PlayerOperator.of(STEVE, "Steve"),
            "in-game");

    private InetAddress other;
    private InetAddress elsewhere;

    @BeforeEach
    void addresses() throws Exception {
        this.other = InetAddress.getByName("198.51.100.4");
        this.elsewhere = InetAddress.getByName("192.0.2.200");
    }

    private Punishment punish(final PunishmentType type, final Victim victim, final Actor by) {
        return this.punish(type, victim, by, Duration.ofDays(30));
    }

    private Punishment punish(final PunishmentType type, final Victim victim, final Actor by,
            final Duration duration) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type, victim,
                by).duration(duration).build(), PunishOptions.defaults()).join())
                .punishment();
    }

    private Punishment reload(final Punishment punishment) {
        return this.service.byId(punishment.id()).join().orElseThrow();
    }

    private LoginDecision login(final UUID uuid, final InetAddress address) {
        return this.loginGate.check(new LoginAttempt(uuid, "Someone", address, null)).join();
    }

    private void connect(final UUID uuid, final String name, final InetAddress address) {
        this.players.recordConnection(uuid, name, this.now.get(), address, "lobby").join();
    }

    private static <T> T ok(final PlayerDataResult<T> result) {
        Assertions.assertThat(result).isInstanceOf(PlayerDataResult.Success.class);
        return ((PlayerDataResult.Success<T>) result).value();
    }

    private String auditValues() {
        final List<String> values = this.read(dsl -> dsl.select(
                        SakuraTables.AUDIT_LOG.OLD_VALUE, SakuraTables.AUDIT_LOG.NEW_VALUE)
                .from(SakuraTables.AUDIT_LOG)
                .fetch(row -> Objects.toString(row.value1(), "") + " "
                        + Objects.toString(row.value2(), "")));
        return String.join("\n", values);
    }

    private byte[] hash(final InetAddress address) {
        return this.hasher.hash(address);
    }

    /** The plain text {@code sb_addresses} holds for the address; null when redacted. */
    private @Nullable InetAddress plaintext(final InetAddress address) {
        return this.read(dsl -> dsl.select(SakuraTables.ADDRESSES.ADDRESS)
                .from(SakuraTables.ADDRESSES)
                .where(SakuraTables.ADDRESSES.HASH.eq(this.hash(address)))
                .fetchSingle(SakuraTables.ADDRESSES.ADDRESS));
    }

    private List<String> history(final UUID uuid) {
        return this.read(dsl -> dsl.select(SakuraTables.PLAYER_ADDRESSES.ADDRESS_HASH)
                .from(SakuraTables.PLAYER_ADDRESSES)
                .where(SakuraTables.PLAYER_ADDRESSES.UUID.eq(uuid))
                .fetch(row -> HexFormat.of().formatHex(row.value1())));
    }

    private String hex(final InetAddress address) {
        return HexFormat.of().formatHex(this.hash(address));
    }

    @Test
    void anExportHasEverythingAboutTheAccount() throws Exception {
        this.connect(STEVE, "Steve", this.home);
        this.connect(STEVE, "Steve", this.other);
        final Punishment ban = this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE),
                MODERATOR);
        // Steve acts as staff, online.
        this.platform.join(STEVE, "Steve", this.home).grant(staffPermissions());
        final Punishment issued = this.punish(PunishmentType.WARN, PlayerVictim.of(ALEX),
                STEVE_STAFF);
        this.allowList.allow(STEVE, MODERATOR, "streamer").join();
        // An audit entry about Steve that names an address (by token).
        this.players.forget(STEVE, this.other, MODERATOR, this.now.get()).join();

        final PlayerDataExport export = ok(this.playerData.export(STEVE, MODERATOR).join());
        Assertions.assertThat(export.profile()).hasValueSatisfying(profile ->
                Assertions.assertThat(profile.name()).isEqualTo("Steve"));
        Assertions.assertThat(export.names()).hasSize(1);
        Assertions.assertThat(export.addresses()).singleElement().satisfies(address ->
                Assertions.assertThat(address.address()).contains(this.home));
        Assertions.assertThat(export.received()).extracting(Punishment::id)
                .containsExactly(ban.id());
        Assertions.assertThat(export.issued()).extracting(Punishment::id)
                .containsExactly(issued.id());
        Assertions.assertThat(export.allowEntries()).hasSize(1);
        // Tokens are resolved: the address, never "addr:".
        Assertions.assertThat(export.auditEntries()).anySatisfy(entry ->
                Assertions.assertThat(entry.oldValue()).contains(this.other.getHostAddress()));
        Assertions.assertThat(export.auditEntries()).allSatisfy(entry -> {
            Assertions.assertThat(entry.oldValue().orElse("")).doesNotContain("addr:");
            Assertions.assertThat(entry.newValue().orElse("")).doesNotContain("addr:");
        });
    }

    @Test
    void anExportAfterAnEraseHasHashesWithoutAddresses() {
        this.connect(STEVE, "Steve", this.home);
        this.connect(STEVE, "Steve", this.other);
        this.players.forget(STEVE, this.other, MODERATOR, this.now.get()).join();
        ok(this.playerData.erase(STEVE, MODERATOR).join());

        final PlayerDataExport export = ok(this.playerData.export(STEVE, MODERATOR).join());

        Assertions.assertThat(export.addresses()).singleElement().satisfies(address -> {
            Assertions.assertThat(address.address()).isEmpty();
            Assertions.assertThat(address.hash()).isEqualTo(this.hex(this.home));
        });
        Assertions.assertThat(export.profile()).hasValueSatisfying(profile ->
                Assertions.assertThat(profile.name()).isEqualTo(STEVE.toString()));
        Assertions.assertThat(export.auditEntries()).anySatisfy(entry -> Assertions
                .assertThat(entry.oldValue()).contains("erased"));
        Assertions.assertThat(export.auditEntries().toString())
                .doesNotContain(this.other.getHostAddress())
                .doesNotContain(this.home.getHostAddress());
    }

    @Test
    void erasingKeepsTheLinksAndRemovesOnlyNamesAndPlainText() {
        this.connect(STEVE, "Steve", this.other);
        this.connect(STEVE, "Steve", this.home);
        // Composite ban with evidence: kept with its hash, evidence gone.
        final Punishment composite = this.punish(PunishmentType.BAN,
                CompositeVictim.of(STEVE, this.home), MODERATOR);
        this.service.attachEvidence(composite.id(), EvidenceRef.of("https://example.org/e"),
                MODERATOR).join();
        // Ended mute: kept.
        final Punishment mute = this.punish(PunishmentType.MUTE, PlayerVictim.of(STEVE),
                MODERATOR);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(mute.id()),
                MODERATOR).build()).join();
        // An address ban on one of his addresses: redacted. One on a stranger's: untouched.
        final Punishment address = this.punish(PunishmentType.BAN, AddressVictim.of(this.other),
                MODERATOR);
        final Punishment stranger = this.punish(PunishmentType.BAN,
                AddressVictim.of(this.elsewhere), MODERATOR);
        // What Steve did as staff keeps his UUID but not his name.
        // Steve acts as staff, online.
        this.platform.join(STEVE, "Steve", this.home).grant(staffPermissions());
        final Punishment issued = this.punish(PunishmentType.WARN, PlayerVictim.of(ALEX),
                STEVE_STAFF);
        this.service.attachEvidence(issued.id(), EvidenceRef.of("https://example.org/w"),
                STEVE_STAFF).join();
        // His template use as staff keeps his UUID but not his name either.
        this.templates.create(TemplateBuilder.preset("spam", PunishmentType.MUTE)
                .reason("Spam").build(), CONSOLE).join();
        Assertions.assertThat(this.service.punish(DraftPunishment.builder(PunishmentType.MUTE,
                PlayerVictim.of(ALEX), STEVE_STAFF).template("spam").build(),
                PunishOptions.defaults()).join()).isInstanceOf(PunishResult.Success.class);
        this.allowList.allow(this.elsewhere, STEVE_STAFF, null).join();
        this.allowList.allow(this.home, MODERATOR, null).join();
        this.allowList.allow(STEVE, MODERATOR, "streamer").join();
        this.names.put(STEVE, "Steve");

        final EraseResult erased = ok(this.playerData.erase(STEVE, MODERATOR).join());

        Assertions.assertThat(erased.namesRemoved()).isEqualTo(1);
        Assertions.assertThat(erased.addressesRedacted()).isEqualTo(2);
        Assertions.assertThat(erased.evidenceRemoved()).isEqualTo(1);
        Assertions.assertThat(erased.punishmentsKept()).isEqualTo(2);
        Assertions.assertThat(erased.namesRedacted()).isGreaterThanOrEqualTo(4);

        // The links stay: history, last address, composite victim, issued address, allow list.
        Assertions.assertThat(this.history(STEVE))
                .containsExactlyInAnyOrder(this.hex(this.home), this.hex(this.other));
        final byte[] last = this.read(dsl -> dsl.select(SakuraTables.PLAYERS.LAST_ADDRESS_HASH)
                .from(SakuraTables.PLAYERS).where(SakuraTables.PLAYERS.UUID.eq(STEVE))
                .fetchSingle(SakuraTables.PLAYERS.LAST_ADDRESS_HASH));
        Assertions.assertThat(last).isEqualTo(this.hash(this.home));
        Assertions.assertThat(this.count(SakuraTables.VICTIMS,
                SakuraTables.VICTIMS.KIND.eq(VictimKind.COMPOSITE)
                        .and(SakuraTables.VICTIMS.UUID.eq(STEVE))
                        .and(SakuraTables.VICTIMS.ADDRESS_HASH.eq(this.hash(this.home)))))
                .isOne();
        Assertions.assertThat(this.reload(composite).issuedAddress()).hasValueSatisfying(at -> {
            Assertions.assertThat(at.hash()).isEqualTo(this.hex(this.home));
            Assertions.assertThat(at.redacted()).isTrue();
        });
        Assertions.assertThat(this.count(SakuraTables.ALLOWED_ADDRESSES)).isEqualTo(2);
        // Only the plain text of his addresses is gone, everywhere.
        Assertions.assertThat(this.plaintext(this.home)).isNull();
        Assertions.assertThat(this.plaintext(this.other)).isNull();
        Assertions.assertThat(this.plaintext(this.elsewhere)).isEqualTo(this.elsewhere);

        Assertions.assertThat(this.reload(mute).end()).isPresent();
        final Punishment kept = this.reload(composite);
        Assertions.assertThat(kept.victim()).isInstanceOfSatisfying(ErasedAddressVictim.class,
                victim -> Assertions.assertThat(victim.uuid()).contains(STEVE));
        Assertions.assertThat(kept.evidence()).isEmpty();
        Assertions.assertThat(kept.isActiveAt(this.now.get())).isTrue();
        Assertions.assertThat(this.reload(address).victim())
                .isInstanceOfSatisfying(ErasedAddressVictim.class,
                        victim -> Assertions.assertThat(victim.uuid()).isEmpty());
        Assertions.assertThat(this.reload(stranger).victim())
                .isEqualTo(AddressVictim.of(this.elsewhere));
        final Punishment warn = this.reload(issued);
        Assertions.assertThat(warn.operator()).isEqualTo(PlayerOperator.of(STEVE, "erased"));
        Assertions.assertThat(warn.evidence()).singleElement().satisfies(evidence ->
                Assertions.assertThat(evidence.addedBy().operator())
                        .isEqualTo(PlayerOperator.of(STEVE, "erased")));
        Assertions.assertThat(this.service.activeBan(STEVE, null,
                GlobalScope.INSTANCE).join()).isPresent();

        // The profile row stays (its history hangs off it) without his name: it reads as his
        // UUID, which is no name to look him up by.
        Assertions.assertThat(this.players.profile(STEVE).join()).hasValueSatisfying(profile ->
                Assertions.assertThat(profile.name()).isEqualTo(STEVE.toString()));
        Assertions.assertThat(this.players.profile(STEVE.toString()).join()).isEmpty();
        Assertions.assertThat(this.players.profile("Steve").join()).isEmpty();
        Assertions.assertThat(this.players.profile("erased").join()).isEmpty();
        Assertions.assertThat(this.players.lastUuid("Steve").join()).isEmpty();
        Assertions.assertThat(this.names.name(STEVE)).isEmpty();
        Assertions.assertThat(this.count(SakuraTables.PLAYER_NAMES)).isZero();
        Assertions.assertThat(this.count(SakuraTables.TEMPLATE_USES,
                SakuraTables.TEMPLATE_USES.OPERATOR_UUID.eq(STEVE)
                        .and(SakuraTables.TEMPLATE_USES.OPERATOR_NAME.eq("erased"))))
                .isEqualTo(1);
        Assertions.assertThat(this.count(SakuraTables.ALLOWED_PLAYERS,
                SakuraTables.ALLOWED_PLAYERS.UUID.eq(STEVE))).isEqualTo(1);
        Assertions.assertThat(this.count(SakuraTables.ALLOWED_ADDRESSES,
                SakuraTables.ALLOWED_ADDRESSES.ADDED_BY_NAME.eq("erased"))).isEqualTo(1);
        Assertions.assertThat(this.count(SakuraTables.AUDIT_LOG,
                SakuraTables.AUDIT_LOG.ACTOR_KIND.eq(OperatorKind.PLAYER)
                        .and(SakuraTables.AUDIT_LOG.ACTOR_UUID.eq(STEVE))))
                .isPositive()
                .isEqualTo(this.count(SakuraTables.AUDIT_LOG,
                        SakuraTables.AUDIT_LOG.ACTOR_NAME.eq("erased")));

        // Audit values never held his addresses as text, and the erase didn't rewrite them.
        Assertions.assertThat(this.auditValues())
                .doesNotContain(this.home.getHostAddress())
                .doesNotContain(this.other.getHostAddress())
                .contains("addr:" + this.hex(this.home))
                .contains("addr:" + this.hex(this.other))
                .contains(STEVE.toString());
        final String summary = this.read(dsl -> dsl.select(SakuraTables.AUDIT_LOG.NEW_VALUE)
                .from(SakuraTables.AUDIT_LOG)
                .where(SakuraTables.AUDIT_LOG.ACTION.eq(AuditAction.ERASE))
                .and(SakuraTables.AUDIT_LOG.SUBJECT_TYPE.eq(SubjectType.PLAYER))
                .and(SakuraTables.AUDIT_LOG.SUBJECT_ID.eq(STEVE.toString()))
                .fetchSingle(SakuraTables.AUDIT_LOG.NEW_VALUE));
        Assertions.assertThat(summary).isEqualTo("names=1, addresses_redacted=2, evidence=1,"
                + " punishments_kept=2, names_redacted=" + erased.namesRedacted());
        Assertions.assertThat(this.published).anySatisfy(packet -> Assertions.assertThat(packet)
                .isInstanceOf(SyncPacket.PlayerDataErasedPacket.class));
        Assertions.assertThat(this.events(PlayerDataErasedEvent.class)).hasSize(1);
    }

    @Test
    void sharedAddressesAreRedactedForEveryAccount() {
        this.connect(STEVE, "Steve", this.other);
        this.connect(ALEX, "Alex", this.other);
        this.connect(STEVE, "Steve", this.home);
        final Punishment shared = this.punish(PunishmentType.BAN, AddressVictim.of(this.other),
                MODERATOR);
        // Alex's own composite on Steve's address: its address is Steve's, so it goes too.
        final Punishment alexs = this.punish(PunishmentType.MUTE,
                CompositeVictim.of(ALEX, this.home), MODERATOR);

        final EraseResult erased = ok(this.playerData.erase(STEVE, MODERATOR).join());

        Assertions.assertThat(erased.addressesRedacted()).isEqualTo(2);
        Assertions.assertThat(this.reload(shared).victim())
                .isInstanceOf(ErasedAddressVictim.class);
        Assertions.assertThat(this.reload(alexs).victim())
                .isInstanceOfSatisfying(ErasedAddressVictim.class, victim ->
                        Assertions.assertThat(victim.uuid()).contains(ALEX));
        // Alex's history still has the address, as an erased one.
        Assertions.assertThat(this.players.addresses(ALEX).join()).singleElement()
                .satisfies(record -> {
                    Assertions.assertThat(record.address()).isEmpty();
                    Assertions.assertThat(record.hash()).isEqualTo(this.hex(this.other));
                });
    }

    @ParameterizedTest
    @EnumSource(value = AddressStrictness.class, names = {"NORMAL", "STERN", "STRICT"})
    void altsStillLinkTheErasedAccount(final AddressStrictness strictness) {
        this.connect(STEVE, "Steve", this.other);
        this.connect(ALEX, "Alex", this.other);

        ok(this.playerData.erase(STEVE, MODERATOR).join());

        Assertions.assertThat(this.altService.alts(ALEX, strictness).join()).singleElement()
                .satisfies(alt -> {
                    Assertions.assertThat(alt.account().uuid()).isEqualTo(STEVE);
                    Assertions.assertThat(alt.account().name()).isEqualTo(STEVE.toString());
                    Assertions.assertThat(alt.sharedAddresses()).singleElement()
                            .satisfies(address -> {
                                Assertions.assertThat(address.redacted()).isTrue();
                                Assertions.assertThat(address.hash())
                                        .isEqualTo(this.hex(this.other));
                            });
                });
        Assertions.assertThat(this.altService.alts(STEVE, strictness).join())
                .extracting(alt -> alt.account().uuid()).containsExactly(ALEX);
    }

    @Test
    void anIpBanStillRefusesTheErasedAccountAndItsAddress() {
        this.connect(STEVE, "Steve", this.other);
        this.punish(PunishmentType.BAN, AddressVictim.of(this.other), MODERATOR);

        ok(this.playerData.erase(STEVE, MODERATOR).join());

        Assertions.assertThat(this.login(UUID.randomUUID(), this.other))
                .isInstanceOf(LoginDecision.Denied.class);
        // Under NORMAL strictness his kept history still counts from another address.
        Assertions.assertThat(this.login(STEVE, this.elsewhere))
                .isInstanceOf(LoginDecision.Denied.class);
    }

    @Test
    void theNextLoginRestoresThePlainTextAndChangesNothingElse() {
        this.connect(STEVE, "Steve", this.other);
        this.connect(STEVE, "Steve", this.home);
        ok(this.playerData.erase(STEVE, MODERATOR).join());
        final long rows = this.count(SakuraTables.ADDRESSES);

        this.now.set(this.now.get().plus(Duration.ofHours(1)));
        this.connect(STEVE, "Steve", this.home);

        Assertions.assertThat(this.plaintext(this.home)).isEqualTo(this.home);
        Assertions.assertThat(this.plaintext(this.other)).isNull();
        Assertions.assertThat(this.count(SakuraTables.ADDRESSES)).isEqualTo(rows);
        Assertions.assertThat(this.history(STEVE)).hasSize(2);
        Assertions.assertThat(this.players.profile(STEVE).join()).hasValueSatisfying(profile ->
                Assertions.assertThat(profile.name()).isEqualTo("Steve"));
        Assertions.assertThat(this.players.profile("Steve").join()).isPresent();
    }

    @Test
    void anErasedAddressBanStillDeniesThatAddressAndGetsItBackAtLogin() {
        this.connect(STEVE, "Steve", this.other);
        final Punishment ban = this.punish(PunishmentType.BAN, AddressVictim.of(this.other),
                MODERATOR);
        ok(this.playerData.erase(STEVE, MODERATOR).join());
        // Seen on the address after the erase: under NORMAL strictness that history counts.
        this.connect(ALEX, "Alex", this.other);
        // That join gave the address back (D46: a redaction isn't sticky); redacted again, so
        // the history is matched by its hash alone.
        this.redact(this.other);

        // Matched through Alex's history, not his connection: the row stays erased.
        Assertions.assertThat(this.login(ALEX, this.elsewhere))
                .isInstanceOf(LoginDecision.Denied.class);
        Assertions.assertThat(this.reload(ban).victim()).isInstanceOf(ErasedAddressVictim.class);
        Assertions.assertThat(this.login(UUID.randomUUID(), this.elsewhere))
                .isInstanceOf(LoginDecision.Allowed.class);

        Assertions.assertThat(this.login(UUID.randomUUID(), this.other))
                .isInstanceOf(LoginDecision.Denied.class);
        Assertions.assertThat(this.reload(ban).victim()).isEqualTo(AddressVictim.of(this.other));
    }

    @Test
    void anErasedCompositeBanStillDeniesAndGetsItsAddressBackFromItsAccount() {
        this.connect(STEVE, "Steve", this.home);
        final Punishment ban = this.punish(PunishmentType.BAN,
                CompositeVictim.of(STEVE, this.home), MODERATOR);
        ok(this.playerData.erase(STEVE, MODERATOR).join());

        Assertions.assertThat(this.login(STEVE, this.elsewhere))
                .isInstanceOf(LoginDecision.Denied.class);
        Assertions.assertThat(this.reload(ban).victim()).isInstanceOf(ErasedAddressVictim.class);
        Assertions.assertThat(this.service.query(PunishmentQuery.builder()
                .applicableTo(PunishmentQuery.Applicability.of(STEVE, null,
                        this.config.settings().enforcement().addressStrictness()))
                .build()).join().items()).hasSize(1);

        // Any join from the address records it, which gives it back (D46: not sticky). The
        // login records the connection without waiting for it.
        Assertions.assertThat(this.login(UUID.randomUUID(), this.home))
                .isInstanceOf(LoginDecision.Denied.class);
        eventually(() -> this.reload(ban).victim()
                .equals(CompositeVictim.of(STEVE, this.home)));
        Assertions.assertThat(this.login(STEVE, this.home))
                .isInstanceOf(LoginDecision.Denied.class);
    }

    @ParameterizedTest
    @EnumSource(value = AddressStrictness.class, names = {"NORMAL", "STERN", "STRICT"})
    void anErasedAddressMatchesThroughAddressHistories(final AddressStrictness strictness)
            throws Exception {
        final UUID bob = UUID.randomUUID();
        final InetAddress shared = InetAddress.getByName("192.0.2.77");
        this.connect(STEVE, "Steve", this.other);
        final Punishment ban = this.punish(PunishmentType.BAN, AddressVictim.of(this.other),
                MODERATOR);
        ok(this.playerData.erase(STEVE, MODERATOR).join());
        // Bob used the address; Alex shares another address with Bob.
        this.connect(bob, "Bob", this.other);
        this.connect(bob, "Bob", shared);
        this.connect(ALEX, "Alex", shared);
        // Bob's join gave the address back (D46); redacted again, so only hashes match.
        this.redact(this.other);

        Assertions.assertThat(this.applicable(bob, strictness)).containsExactly(ban.id());
        if (strictness == AddressStrictness.NORMAL) {
            Assertions.assertThat(this.applicable(ALEX, strictness)).isEmpty();
        } else {
            Assertions.assertThat(this.applicable(ALEX, strictness)).containsExactly(ban.id());
        }
        Assertions.assertThat(this.reload(ban).victim()).isInstanceOf(ErasedAddressVictim.class);
    }

    private void redact(final InetAddress address) {
        this.read(dsl -> dsl.update(SakuraTables.ADDRESSES)
                .setNull(SakuraTables.ADDRESSES.ADDRESS)
                .where(SakuraTables.ADDRESSES.HASH.eq(this.hasher.hash(address)))
                .execute());
    }

    private List<Long> applicable(final UUID uuid, final AddressStrictness strictness) {
        return this.service.query(PunishmentQuery.builder()
                        .applicableTo(PunishmentQuery.Applicability.of(uuid, this.elsewhere,
                                strictness))
                        .build()).join().items().stream()
                .map(Punishment::id)
                .toList();
    }

    @Test
    void anErasedAddressBanIsFoundAndRevokedByItsAddress() {
        this.connect(STEVE, "Steve", this.other);
        final Punishment ban = this.punish(PunishmentType.BAN, AddressVictim.of(this.other),
                MODERATOR);
        ok(this.playerData.erase(STEVE, MODERATOR).join());

        Assertions.assertThat(this.service.query(PunishmentQuery.builder()
                .victim(AddressVictim.of(this.other)).build()).join().items())
                .extracting(Punishment::id).containsExactly(ban.id());
        final RevokeResult result = this.service.revoke(RevocationRequest.builder(
                RevocationTarget.ByVictim.of(PunishmentType.BAN, AddressVictim.of(this.other),
                        null), MODERATOR).build()).join();

        Assertions.assertThat(result).isInstanceOfSatisfying(RevokeResult.Success.class,
                success -> Assertions.assertThat(success.revoked()).extracting(Punishment::id)
                        .containsExactly(ban.id()));
        Assertions.assertThat(this.login(UUID.randomUUID(), this.other))
                .isInstanceOf(LoginDecision.Allowed.class);
    }

    @Test
    void punishingTheAddressAgainRestoresTheSameVictim() {
        this.connect(STEVE, "Steve", this.other);
        final Punishment ban = this.punish(PunishmentType.BAN, AddressVictim.of(this.other),
                MODERATOR);
        ok(this.playerData.erase(STEVE, MODERATOR).join());
        Assertions.assertThat(this.reload(ban).victim()).isInstanceOf(ErasedAddressVictim.class);

        final Punishment mute = this.punish(PunishmentType.MUTE, AddressVictim.of(this.other),
                MODERATOR);

        Assertions.assertThat(this.reload(ban).victim()).isEqualTo(AddressVictim.of(this.other));
        Assertions.assertThat(mute.victim()).isEqualTo(AddressVictim.of(this.other));
        Assertions.assertThat(this.count(SakuraTables.VICTIMS,
                SakuraTables.VICTIMS.KIND.eq(VictimKind.ADDRESS))).isEqualTo(1);
    }

    @Test
    void draftsCantNameAnErasedVictim() {
        Assertions.assertThatThrownBy(() -> this.service.punish(DraftPunishment.builder(
                        PunishmentType.BAN, ErasedAddressVictim.of("ab".repeat(32), null),
                        MODERATOR).build(), PunishOptions.defaults()).join())
                .isInstanceOf(ValidationException.class);
    }
}
