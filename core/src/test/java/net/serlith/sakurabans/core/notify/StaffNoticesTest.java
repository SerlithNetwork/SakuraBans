package net.serlith.sakurabans.core.notify;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.enforce.ChatDecision;
import net.serlith.sakurabans.core.enforce.LoginDecision;
import net.serlith.sakurabans.core.enforce.SyncReceiver;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.AdminResult;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.util.*;
import java.util.function.Predicate;

/**
 * Attempt and alt notices: the origin throttles, tells its staff and publishes once;
 * receivers only render. Quiet punishments announce no attempts, and a ban holds the join
 * notices of its players for a while, so a proxy's fallback isn't announced.
 */
class StaffNoticesTest extends ServiceTest {

    private static final UUID BOB = UUID.fromString("2b1c9e5a-7f3d-4c8e-9a6b-1d2e3f4a5b6c");

    private FakeOnlinePlayer joinStaff;
    private FakeOnlinePlayer chatStaff;
    private FakeOnlinePlayer bystander;
    private SyncReceiver receiver;
    private InetAddress elsewhere;

    @Override
    protected String configYaml() {
        // No public lines: every message a player gets here is a staff notice.
        return "alts:\n  join-notification:\n    only-if-punished: false\n"
                + "notifications:\n  public: []\n";
    }

    @BeforeEach
    void staff() {
        this.elsewhere = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.joinStaff = this.join("JoinStaff", Permissions.NOTIFY_ATTEMPT_JOIN);
        this.chatStaff = this.join("ChatStaff", Permissions.NOTIFY_ATTEMPT_CHAT);
        this.bystander = this.join("Bystander");
        this.receiver = this.syncReceiver();
        this.names.put(STEVE, "Steve");
    }

    private FakeOnlinePlayer join(final String name, final String... permissions) {
        return this.platform.join(UUID.randomUUID(), name, this.elsewhere).grant(permissions);
    }

    private Punishment punish(final PunishmentType type, final Victim victim,
            final Visibility visibility, final boolean enforce) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type, victim,
                        MODERATOR).reason("xray").build(), PunishOptions.builder()
                .visibility(visibility).enforce(enforce).build()).join()).punishment();
    }

    private Punishment ban(final Visibility visibility) {
        return this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), visibility, true);
    }

    private LoginDecision login(final UUID uuid, final String name) {
        return this.loginGate.check(new LoginAttempt(uuid, name, this.home, null)).join();
    }

    private FakeOnlinePlayer steveOnline() {
        this.login(STEVE, "Steve");
        eventually(() -> this.mutes.loaded(STEVE));
        return this.platform.join(STEVE, "Steve", this.home);
    }

    private List<SyncPacket.StaffNoticePacket> notices() {
        return this.published.stream()
                .filter(SyncPacket.StaffNoticePacket.class::isInstance)
                .map(SyncPacket.StaffNoticePacket.class::cast)
                .toList();
    }

    private static List<String> texts(final FakeOnlinePlayer player) {
        return player.messages().stream().map(ServiceTest::plain).toList();
    }

    private List<String> console() {
        return this.platform.consoleMessages().stream().map(ServiceTest::plain).toList();
    }

    private long consoleLines(final Predicate<String> line) {
        return this.console().stream().filter(line).count();
    }

    private void handle(final SyncPacket packet) {
        this.receiver.handle(packet).join();
    }

    private void attemptThrottle(final String value) {
        Assertions.assertThat(this.settingsService.change(GlobalScope.INSTANCE,
                Map.of("notifications.attempt-throttle", value), Set.of(),
                this.settingsService.version(GlobalScope.INSTANCE), CONSOLE).join())
                .isInstanceOf(AdminResult.Ok.class);
    }

    @Test
    void joinAttemptsAreAnnouncedHereAndPublishedOnce() {
        final Punishment ban = this.ban(Visibility.NORMAL);
        this.afterTheBanHold();
        this.published.clear();

        Assertions.assertThat(this.login(STEVE, "Steve")).isInstanceOf(LoginDecision.Denied.class);
        Assertions.assertThat(this.login(STEVE, "Steve")).isInstanceOf(LoginDecision.Denied.class);

        Assertions.assertThat(texts(this.joinStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Steve"));
        Assertions.assertThat(this.consoleLines(
                this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN))).isOne();
        Assertions.assertThat(this.bystander.messages()).isEmpty();
        Assertions.assertThat(this.notices()).containsExactly(
                new SyncPacket.JoinAttemptPacket(ban.id(), STEVE, "Steve", null));
    }

    @Test
    void chatAttemptsAreAnnouncedHereAndPublishedOnce() {
        final FakeOnlinePlayer steve = this.steveOnline();
        final Punishment mute = this.punish(PunishmentType.MUTE, PlayerVictim.of(STEVE),
                Visibility.NORMAL, true);
        this.published.clear();

        Assertions.assertThat(this.chatGate.checkChat(steve, "buy gold"))
                .isInstanceOf(ChatDecision.Denied.class);
        Assertions.assertThat(this.chatGate.checkChat(steve, "again"))
                .isInstanceOf(ChatDecision.Denied.class);

        Assertions.assertThat(texts(this.chatStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_CHAT, "name", "Steve", "message",
                        "buy gold"));
        Assertions.assertThat(this.consoleLines(
                this.saying(MessageKey.NOTIFY_ATTEMPT_CHAT))).isOne();
        Assertions.assertThat(this.notices()).containsExactly(
                new SyncPacket.ChatAttemptPacket(mute.id(), STEVE, "Steve", "buy gold"));
    }

    @Test
    void altsOnJoinAreAnnouncedHereAndPublishedOnce() {
        this.players.recordConnection(ALEX, "Alex", this.now.get(), this.home, null).join();
        this.players.recordConnection(BOB, "Bob", this.now.get(), this.home, null).join();
        final FakeOnlinePlayer altStaff = this.join("AltStaff", Permissions.ALTS_NOTIFY);

        this.login(STEVE, "Steve");
        eventually(() -> !altStaff.messages().isEmpty());
        // Within the 30 minutes: neither shown nor sent.
        this.notifications.joinedWithAlts(STEVE, "Steve", List.of(), null, 20, null);

        Assertions.assertThat(texts(altStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ALTS_JOIN, "name", "Steve", "count", 2))
                .contains("Alex", "Bob");
        Assertions.assertThat(this.notices()).singleElement()
                .isInstanceOfSatisfying(SyncPacket.AltsJoinPacket.class, alts -> {
                    Assertions.assertThat(alts.all().count()).isEqualTo(2);
                    Assertions.assertThat(alts.all().shown())
                            .extracting(SyncPacket.AltsJoinPacket.Alt::name)
                            .containsExactlyInAnyOrder("Alex", "Bob");
                    Assertions.assertThat(alts.visible()).contains(alts.all());
                });
    }

    @Test
    void quietPunishmentsAnnounceTheirAttemptsLikeAnyOther() {
        this.ban(Visibility.QUIET);
        final FakeOnlinePlayer alex = this.platform.join(ALEX, "Alex", this.elsewhere);
        this.login(ALEX, "Alex");
        eventually(() -> this.mutes.loaded(ALEX));
        this.punish(PunishmentType.MUTE, PlayerVictim.of(ALEX), Visibility.QUIET, true);
        this.afterTheBanHold();
        this.published.clear();
        final int console = this.platform.consoleMessages().size();

        Assertions.assertThat(this.login(STEVE, "Steve")).isInstanceOf(LoginDecision.Denied.class);
        Assertions.assertThat(this.chatGate.checkChat(alex, "hello"))
                .isInstanceOfSatisfying(ChatDecision.Denied.class, denied ->
                        Assertions.assertThat(plain(denied.message()))
                                .matches(this.saying(MessageKey.CHAT_MUTED)));
        Assertions.assertThat(this.chatGate.checkCommand(alex, "/msg Steve hello"))
                .isInstanceOf(ChatDecision.Denied.class);

        // --quiet kept the two commands to themselves; these come later and aren't theirs.
        Assertions.assertThat(console).as("the quiet commands told the console nothing").isZero();
        Assertions.assertThat(texts(this.joinStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Steve"));
        // The command right after the message is throttled, as for any mute.
        Assertions.assertThat(texts(this.chatStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_CHAT, "name", "Alex", "message",
                        "hello"));
        Assertions.assertThat(this.platform.consoleMessages()).hasSize(2);
        Assertions.assertThat(this.notices()).satisfiesExactly(
                notice -> Assertions.assertThat(notice)
                        .isInstanceOf(SyncPacket.JoinAttemptPacket.class),
                notice -> Assertions.assertThat(notice)
                        .isInstanceOf(SyncPacket.ChatAttemptPacket.class));
    }

    @Test
    void silentAndHiddenPunishmentsStillAnnounceAttempts() {
        this.ban(Visibility.SILENT);
        final FakeOnlinePlayer alex = this.platform.join(ALEX, "Alex", this.elsewhere);
        this.login(ALEX, "Alex");
        eventually(() -> this.mutes.loaded(ALEX));
        this.punish(PunishmentType.MUTE, PlayerVictim.of(ALEX), Visibility.HIDDEN, true);
        this.afterTheBanHold();
        this.published.clear();

        this.login(STEVE, "Steve");
        this.chatGate.checkChat(alex, "hello");

        Assertions.assertThat(texts(this.joinStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Steve"));
        Assertions.assertThat(texts(this.chatStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_CHAT, "name", "Alex"));
        Assertions.assertThat(this.notices()).hasSize(2);
    }

    @Test
    void receivedNoticesReachHoldersAndTheConsoleWithoutThrottleOrPublishing() {
        final Punishment ban = this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE),
                Visibility.NORMAL, false);
        final Punishment mute = this.punish(PunishmentType.MUTE, PlayerVictim.of(STEVE),
                Visibility.HIDDEN, false);
        this.published.clear();
        final SyncPacket.JoinAttemptPacket join =
                new SyncPacket.JoinAttemptPacket(ban.id(), STEVE, "Steve", "Japan");

        this.handle(join);
        this.handle(join);
        this.handle(new SyncPacket.ChatAttemptPacket(mute.id(), STEVE, "Steve", "hi there"));
        this.handle(new SyncPacket.GeoIpAttemptPacket(STEVE, "Steve", null));
        // A punishment that is gone by now: nothing to render.
        this.handle(new SyncPacket.JoinAttemptPacket(404, STEVE, "Steve", null));

        final String refused = this.rendered(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Steve",
                "duration", this.rendered(MessageKey.TIME_PERMANENT), "operator", "Mod",
                "reason", "xray");
        Assertions.assertThat(texts(this.joinStaff)).containsExactly(
                refused, refused, this.rendered(MessageKey.NOTIFY_ATTEMPT_GEOIP, "name", "Steve",
                        "country", this.rendered(MessageKey.GEOIP_UNKNOWN_COUNTRY)));
        Assertions.assertThat(texts(this.chatStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_CHAT, "name", "Steve", "message",
                        "hi there"));
        Assertions.assertThat(this.bystander.messages()).isEmpty();
        Assertions.assertThat(this.consoleLines(
                this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN))).isEqualTo(2);
        Assertions.assertThat(this.consoleLines(
                this.saying(MessageKey.NOTIFY_ATTEMPT_CHAT))).isOne();
        Assertions.assertThat(this.consoleLines(
                this.saying(MessageKey.NOTIFY_ATTEMPT_GEOIP))).isOne();
        Assertions.assertThat(this.published).isEmpty();

        // The receiver kept no throttle: its own attempt is announced and published.
        this.afterTheBanHold();
        this.login(STEVE, "Steve");
        Assertions.assertThat(this.joinStaff.messages()).hasSize(4);
        Assertions.assertThat(this.notices()).hasSize(1);
    }

    @Test
    void receivedNoticesOfQuietPunishmentsAreShownToo() {
        final Punishment ban = this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE),
                Visibility.QUIET, false);
        final Punishment mute = this.punish(PunishmentType.MUTE, PlayerVictim.of(STEVE),
                Visibility.QUIET, false);

        this.handle(new SyncPacket.JoinAttemptPacket(ban.id(), STEVE, "Steve", null));
        this.handle(new SyncPacket.ChatAttemptPacket(mute.id(), STEVE, "Steve", "hi there"));

        Assertions.assertThat(texts(this.joinStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Steve"));
        Assertions.assertThat(texts(this.chatStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_CHAT, "name", "Steve", "message",
                        "hi there"));
    }

    @Test
    void receivedNoticesAreCensoredByTheReceiversRule() {
        Assertions.assertThat(this.messageTemplates.update(Locale.US,
                Map.of("notify.attempt-join", "<name> <victim> <country>"),
                this.messageTemplates.version(Locale.US), CONSOLE).join())
                .isInstanceOf(AdminResult.Ok.class);
        final FakeOnlinePlayer viewer = this.join("Viewer", Permissions.NOTIFY_ATTEMPT_JOIN,
                Permissions.VIEW_IPS);
        final Punishment ban = this.punish(PunishmentType.BAN, AddressVictim.of(this.home),
                Visibility.NORMAL, false);

        this.handle(new SyncPacket.JoinAttemptPacket(ban.id(), STEVE, "Steve", "Japan"));

        Assertions.assertThat(texts(this.joinStaff)).singleElement().asString()
                .startsWith("Steve 203.*.*.*").doesNotContain("203.0.113.7").endsWith("Japan");
        Assertions.assertThat(texts(viewer)).singleElement()
                .isEqualTo("Steve 203.0.113.7 Japan");
        Assertions.assertThat(this.console()).last().isEqualTo("Steve 203.0.113.7 Japan");
    }

    @Test
    void receivedAltNoticesKeepThePerViewerRule() {
        Assertions.assertThat(this.messageTemplates.update(Locale.US,
                Map.of("notify.alts.punished-name", "[<name>]", "notify.alts.name", "<name>"),
                this.messageTemplates.version(Locale.US), CONSOLE).join())
                .isInstanceOf(AdminResult.Ok.class);
        this.published.clear();
        final FakeOnlinePlayer all = this.join("All", Permissions.ALTS_NOTIFY,
                Permissions.ALTS_VIEW_HIDDEN);
        final FakeOnlinePlayer some = this.join("Some", Permissions.ALTS_NOTIFY);
        final SyncPacket.AltsJoinPacket.Alt alex = new SyncPacket.AltsJoinPacket.Alt("Alex", true);
        final SyncPacket.AltsJoinPacket.Alt bob = new SyncPacket.AltsJoinPacket.Alt("Bob", false);
        final SyncPacket.AltsJoinPacket.Alt hidden =
                new SyncPacket.AltsJoinPacket.Alt("Hidden", false);

        this.handle(new SyncPacket.AltsJoinPacket(STEVE, "Steve",
                new SyncPacket.AltsJoinPacket.Alts(5, List.of(alex, bob, hidden)),
                new SyncPacket.AltsJoinPacket.Alts(4, List.of(alex, bob)), "Japan"));

        Assertions.assertThat(texts(all)).singleElement()
                .isEqualTo(this.rendered(MessageKey.NOTIFY_ALTS_JOIN, "name", "Steve", "count",
                        5, "alts", "[Alex], Bob, Hidden"));
        Assertions.assertThat(texts(some)).singleElement()
                .isEqualTo(this.rendered(MessageKey.NOTIFY_ALTS_JOIN, "name", "Steve", "count",
                        4, "alts", "[Alex], Bob"));
        Assertions.assertThat(this.consoleLines(
                this.saying(MessageKey.NOTIFY_ALTS_JOIN, "count", 5))).isOne();
        Assertions.assertThat(this.joinStaff.messages()).isEmpty();

        // Nothing for staff without viewhidden (a hidden player joined), all for the others.
        this.handle(new SyncPacket.AltsJoinPacket(STEVE, "Steve",
                new SyncPacket.AltsJoinPacket.Alts(1, List.of(hidden)), null, null));
        Assertions.assertThat(all.messages()).hasSize(2);
        Assertions.assertThat(some.messages()).hasSize(1);
        Assertions.assertThat(this.consoleLines(
                this.saying(MessageKey.NOTIFY_ALTS_JOIN, "count", 1))).isOne();
        Assertions.assertThat(this.published).isEmpty();
    }

    @Test
    void locallyEnforcedBansHoldTheJoinNoticeForTheThrottleWindow() {
        this.steveOnline();
        this.ban(Visibility.NORMAL);
        this.published.clear();

        // The proxy's fallback: refused, but nobody is told.
        Assertions.assertThat(this.login(STEVE, "Steve")).isInstanceOf(LoginDecision.Denied.class);
        this.now.set(this.now.get().plusSeconds(29));
        this.login(STEVE, "Steve");
        Assertions.assertThat(this.joinStaff.messages()).isEmpty();
        Assertions.assertThat(this.notices()).isEmpty();

        this.now.set(this.now.get().plusSeconds(2));
        this.login(STEVE, "Steve");
        Assertions.assertThat(texts(this.joinStaff)).singleElement().asString()
                .matches(this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN));
        Assertions.assertThat(this.notices()).hasSize(1);
    }

    @Test
    void receivedEnforcementsHoldTheJoinNoticeWhetherOrNotThePlayerIsHere() {
        final Punishment ban = this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE),
                Visibility.NORMAL, false);

        this.handle(SyncPacket.PunishmentEnforcePacket.of(ban.id()));
        this.login(STEVE, "Steve");
        Assertions.assertThat(this.joinStaff.messages()).isEmpty();

        this.afterTheBanHold();
        this.login(STEVE, "Steve");
        Assertions.assertThat(this.joinStaff.messages()).hasSize(1);
    }

    @Test
    void addressBansHoldTheNoticesOfTheirAddressAndOfThePlayersTheyReached() {
        final FakeOnlinePlayer steve = this.steveOnline();
        this.punish(PunishmentType.BAN, AddressVictim.of(this.home), Visibility.NORMAL, true);
        Assertions.assertThat(steve.disconnectReason()).isPresent();

        // Alex wasn't online, but comes from the banned address.
        this.login(STEVE, "Steve");
        this.login(ALEX, "Alex");
        Assertions.assertThat(this.joinStaff.messages()).isEmpty();

        this.afterTheBanHold();
        this.login(ALEX, "Alex");
        Assertions.assertThat(this.joinStaff.messages()).hasSize(1);
    }

    @Test
    void withoutThrottleOnlyTheJustBannedPlayerIsHeldAndOnlyBriefly() {
        this.attemptThrottle("0s");
        this.punish(PunishmentType.BAN, PlayerVictim.of(ALEX), Visibility.NORMAL, true);
        this.afterTheBanHold();
        this.ban(Visibility.NORMAL);

        this.login(ALEX, "Alex");
        this.login(ALEX, "Alex");
        this.now.set(this.now.get().plusSeconds(5));
        this.login(STEVE, "Steve");
        Assertions.assertThat(texts(this.joinStaff)).hasSize(2)
                .allMatch(this.saying(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Alex"));

        this.now.set(this.now.get().plus(NotificationService.FALLBACK_WINDOW));
        this.login(STEVE, "Steve");
        this.login(STEVE, "Steve");
        Assertions.assertThat(texts(this.joinStaff)).hasSize(4);
        Assertions.assertThat(this.notices()).hasSize(4);
    }
}
