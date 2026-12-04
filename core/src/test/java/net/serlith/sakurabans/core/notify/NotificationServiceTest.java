package net.serlith.sakurabans.core.notify;

import net.kyori.adventure.text.Component;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.*;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.model.ActorSources;
import net.serlith.sakurabans.core.model.AdminResult;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

class NotificationServiceTest extends ServiceTest {

    private FakeOnlinePlayer normalStaff;
    private FakeOnlinePlayer silentStaff;
    private FakeOnlinePlayer silentOnlyStaff;
    private FakeOnlinePlayer player;

    private FakeOnlinePlayer join(final String name, final String... permissions) {
        return this.join(UUID.randomUUID(), name, permissions);
    }

    private FakeOnlinePlayer join(final UUID uuid, final String name,
            final String... permissions) {
        final InetAddress address = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        return this.platform.join(uuid, name, address).grant(permissions);
    }

    @BeforeEach
    void staff() {
        this.normalStaff = this.join("Normal", Permissions.notify(PunishmentType.BAN));
        this.silentStaff = this.join("Silent", Permissions.notify(PunishmentType.BAN),
                Permissions.notifySilent(PunishmentType.BAN));
        this.silentOnlyStaff = this.join("SilentOnly",
                Permissions.notifySilent(PunishmentType.BAN));
        this.player = this.join("Player");
        this.names.put(STEVE, "Steve");
    }

    private Punishment ban(final Visibility visibility) {
        return this.ban(MODERATOR, visibility);
    }

    private Punishment ban(final Actor actor, final Visibility visibility) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(
                        PunishmentType.BAN, PlayerVictim.of(STEVE), actor).reason("xray")
                .build(), PunishOptions.builder().visibility(visibility).build()).join())
                .punishment();
    }

    private void revoke(final Punishment punishment, final Visibility visibility) {
        this.revoke(punishment, visibility, null);
    }

    private void revoke(final Punishment punishment, final Visibility visibility,
            final @Nullable String reason) {
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(punishment.id()),
                MODERATOR).visibility(visibility).reason(reason).build()).join();
    }

    private static List<String> texts(final FakeOnlinePlayer player) {
        return player.messages().stream().map(ServiceTest::plain).toList();
    }

    private List<String> console() {
        return this.platform.consoleMessages().stream().map(ServiceTest::plain).toList();
    }

    @Test
    void normalPunishmentsReachNotifyHolders() {
        this.ban(Visibility.NORMAL);

        Assertions.assertThat(texts(this.normalStaff)).singleElement().satisfies(text ->
                Assertions.assertThat(text).contains("Mod", "banned", "Steve", "xray")
                        .doesNotContain("[Silent]"));
        Assertions.assertThat(texts(this.silentStaff)).hasSize(1);
        // Without the notify node, the public line.
        Assertions.assertThat(texts(this.silentOnlyStaff)).singleElement()
                .isEqualTo("SakuraBans ...🖉 Steve was banned by Mod (permanent): xray");
        Assertions.assertThat(texts(this.player)).isEqualTo(texts(this.silentOnlyStaff));
        Assertions.assertThat(this.console()).singleElement().satisfies(text ->
                Assertions.assertThat(text).contains("Mod banned Steve"));
    }

    @Test
    void silentPunishmentsReachSilentHoldersOnlyTagged() {
        this.ban(Visibility.SILENT);

        Assertions.assertThat(this.normalStaff.messages()).isEmpty();
        Assertions.assertThat(texts(this.silentStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text)
                        .startsWith("SakuraBans ...🖉 [Silent]"));
        Assertions.assertThat(texts(this.silentOnlyStaff)).hasSize(1);
        Assertions.assertThat(this.console()).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("[Silent]"));
    }

    @Test
    void hiddenPunishmentsReachTheConsoleOnlyTaggedHidden() {
        this.ban(Visibility.HIDDEN);

        Assertions.assertThat(this.normalStaff.messages()).isEmpty();
        Assertions.assertThat(this.silentStaff.messages()).isEmpty();
        Assertions.assertThat(this.console()).singleElement()
                .satisfies(text -> Assertions.assertThat(text)
                        .startsWith("SakuraBans ...🖉 [Hidden] Mod banned Steve")
                        .doesNotContain("[Silent]"));
    }

    @Test
    void quietPunishmentsAndRevocationsReachNobodyNotEvenTheConsole() {
        final Punishment ban = this.ban(Visibility.QUIET);

        this.revoke(ban, Visibility.QUIET);
        // Quiet to the end: a loud revocation of a quiet ban is still the revoker's choice.
        final Punishment other = this.ban(Visibility.QUIET);
        Assertions.assertThat(this.normalStaff.messages()).isEmpty();
        Assertions.assertThat(this.silentStaff.messages()).isEmpty();
        Assertions.assertThat(this.player.messages()).isEmpty();
        Assertions.assertThat(this.console()).isEmpty();
        // A remote instance enforcing it announces nothing either.
        this.notifications.created(other, Visibility.QUIET,
                NotificationService.Origin.OTHER_INSTANCE);
        Assertions.assertThat(this.console()).isEmpty();
        Assertions.assertThat(this.announced(other)).isEqualTo(Visibility.QUIET);
    }

    @Test
    void normalRevocationsReachTheNotifyHolders() {
        final Punishment ban = this.ban(Visibility.HIDDEN);
        this.revoke(ban, Visibility.NORMAL);

        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text)
                        .isEqualTo("SakuraBans ...🖉 Mod unbanned Steve"));
        Assertions.assertThat(texts(this.silentStaff)).hasSize(1);
        Assertions.assertThat(texts(this.silentOnlyStaff)).singleElement()
                .isEqualTo("SakuraBans ...🖉 Steve was unbanned by Mod");
        Assertions.assertThat(texts(this.player)).isEqualTo(texts(this.silentOnlyStaff));
    }

    @Test
    void silentRevocationsReachTheSilentHoldersOnly() {
        this.revoke(this.ban(Visibility.NORMAL), Visibility.SILENT);

        // One notice each, of the ban; none of the revocation for the basic node.
        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("banned"));
        // The silent-only holder got the public line of the ban, then the silent notice.
        Assertions.assertThat(texts(this.silentOnlyStaff)).hasSize(2).last()
                .satisfies(text -> Assertions.assertThat(text)
                        .startsWith("SakuraBans ...🖉 [Silent] Mod unbanned Steve"));
        Assertions.assertThat(texts(this.silentStaff)).hasSize(2).last()
                .satisfies(text -> Assertions.assertThat(text).contains("[Silent]", "unbanned"));
    }

    @Test
    void hiddenRevocationsReachTheConsoleOnly() {
        this.revoke(this.ban(Visibility.QUIET), Visibility.HIDDEN);

        Assertions.assertThat(this.normalStaff.messages()).isEmpty();
        Assertions.assertThat(this.silentOnlyStaff.messages()).isEmpty();
        Assertions.assertThat(this.console()).singleElement().satisfies(text ->
                Assertions.assertThat(text).contains("[Hidden] Mod unbanned Steve"));
    }

    @Test
    void revocationsShowTheirReasonWhenThereIsOne() {
        this.revoke(this.ban(Visibility.QUIET), Visibility.NORMAL, "appealed");

        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .isEqualTo("SakuraBans ...🖉 Mod unbanned Steve: appealed");
        Assertions.assertThat(this.console()).singleElement()
                .isEqualTo("SakuraBans ...🖉 Mod unbanned Steve: appealed");
    }

    @Test
    void theOperatorOfCommandsGetsOnlyTheReply() {
        // In game: the operator holds every notify node but gets the reply, not the notice.
        final FakeOnlinePlayer operator = this.platform.online(MOD).orElseThrow()
                .grant(Permissions.notify(PunishmentType.BAN),
                        Permissions.notifySilent(PunishmentType.BAN));
        final Punishment ban = this.ban(Visibility.NORMAL);
        this.revoke(ban, Visibility.SILENT, "appealed");

        Assertions.assertThat(operator.messages()).isEmpty();
        Assertions.assertThat(texts(this.normalStaff)).hasSize(1);
        Assertions.assertThat(texts(this.silentStaff)).hasSize(2);
        Assertions.assertThat(this.console()).hasSize(2);

        // Another instance leaves them out too: they got the reply where they are.
        this.notifications.created(ban, Visibility.NORMAL,
                NotificationService.Origin.OTHER_INSTANCE);
        Assertions.assertThat(operator.messages()).isEmpty();
        Assertions.assertThat(texts(this.normalStaff)).hasSize(2);
    }

    @Test
    void theConsoleAsOperatorGetsNoLineWhereItRanTheCommand() {
        final Punishment ban = this.ban(CONSOLE, Visibility.NORMAL);

        // Online staff are told; the console only got its reply.
        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("Console banned Steve"));
        Assertions.assertThat(this.console()).isEmpty();

        // Another instance's console has no reply: it prints the notice.
        this.notifications.created(ban, Visibility.NORMAL,
                NotificationService.Origin.OTHER_INSTANCE);
        Assertions.assertThat(this.console()).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("Console banned Steve"));

        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(ban.id()),
                CONSOLE).build()).join();
        Assertions.assertThat(this.console()).hasSize(1);
        Assertions.assertThat(texts(this.normalStaff)).hasSize(3).last()
                .satisfies(text -> Assertions.assertThat(text).contains("Console unbanned"));
    }

    @Test
    void remoteConsolesAndApiCallersAreToldLikeEveryoneElse() {
        // RCON's reply goes to its client, not to this console.
        this.ban(Actor.of(ConsoleOperator.INSTANCE, ActorSources.RCON), Visibility.NORMAL);
        Assertions.assertThat(this.console()).hasSize(1);

        // Nobody replies to an API caller: an online operator gets the notice.
        this.revoke(this.activeBan(), Visibility.QUIET);
        final FakeOnlinePlayer operator = this.join(ALEX, "Alex", staffPermissions())
                .grant(Permissions.notify(PunishmentType.BAN));
        this.ban(Actor.of(PlayerOperator.of(ALEX, "Alex"), "api:hydra"), Visibility.NORMAL);
        Assertions.assertThat(texts(operator)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("Alex banned Steve"));
        Assertions.assertThat(this.console()).hasSize(2);
    }

    private Punishment activeBan() {
        return this.service.query(PunishmentQuery.builder().types(PunishmentType.BAN)
                .activeOnly(true).build()).join().items().getFirst();
    }

    @Test
    void victimsThisInstanceNeverSawAreNamedFromTheDatabase() {
        this.players.recordConnection(ALEX, "Alex", this.now.get(), this.home, null).join();
        this.names.forget(ALEX);

        this.service.punish(DraftPunishment.builder(PunishmentType.BAN, PlayerVictim.of(ALEX),
                MODERATOR).reason("xray").build(), PunishOptions.defaults()).join();

        eventually(() -> this.normalStaff.messages().size() == 1);
        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("Mod banned Alex")
                        .doesNotContain(ALEX.toString()));
        Assertions.assertThat(this.names.name(ALEX)).contains("Alex");

        // Unknown everywhere: the UUID, as before.
        final UUID stranger = UUID.randomUUID();
        this.service.punish(DraftPunishment.builder(PunishmentType.BAN,
                PlayerVictim.of(stranger), MODERATOR).build(), PunishOptions.defaults()).join();
        eventually(() -> this.normalStaff.messages().size() == 2);
        Assertions.assertThat(texts(this.normalStaff).getLast()).contains(stranger.toString());
    }

    @Test
    void permissionsArePerType() {
        this.service.punish(DraftPunishment.builder(PunishmentType.WARN, PlayerVictim.of(STEVE),
                MODERATOR).build(), PunishOptions.defaults()).join();

        // Not the type of its node: the public line.
        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text)
                        .startsWith("SakuraBans ...🖉 Steve was warned by Mod"));
        Assertions.assertThat(this.console()).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("warned"));
    }

    @Test
    void attemptNoticesAreThrottledPerPlayer() {
        final FakeOnlinePlayer watcher = this.join("Watcher", Permissions.NOTIFY_ATTEMPT_JOIN);
        final Punishment ban = this.ban(Visibility.HIDDEN);
        // Past the hold of the ban's own enforcement.
        this.now.set(this.now.get().plus(Duration.ofMinutes(1)));

        this.notifications.attemptedJoin(new LoginAttempt(STEVE, "Steve", this.home, null), ban,
                null);
        this.notifications.attemptedJoin(new LoginAttempt(STEVE, "STEVE", this.home, null), ban,
                null);
        this.notifications.attemptedJoin(new LoginAttempt(ALEX, "Alex", this.home, null), ban,
                null);

        Assertions.assertThat(texts(watcher)).hasSize(2);
        Assertions.assertThat(watcher.messages()).doesNotContain(Component.empty());
    }

    @Test
    void attemptNoticesAreSentHoweverThePunishmentWasAnnounced() {
        final FakeOnlinePlayer watcher = this.join("Watcher", Permissions.NOTIFY_ATTEMPT_JOIN,
                Permissions.NOTIFY_ATTEMPT_CHAT);
        final Punishment ban = this.ban(Visibility.QUIET);
        final Punishment mute = this.punish(PunishmentType.MUTE, Visibility.QUIET);
        Assertions.assertThat(this.console()).as("the quiet commands told nobody").isEmpty();
        this.now.set(this.now.get().plus(Duration.ofMinutes(1)));
        this.published.clear();

        // The flag announced the command; a refused join or message comes later.
        this.notifications.attemptedJoin(new LoginAttempt(STEVE, "Steve", this.home, null), ban,
                null);
        final FakeOnlinePlayer steve = this.join(STEVE, "Steve");
        this.notifications.attemptedChat(steve, mute, "hello");

        Assertions.assertThat(texts(watcher)).satisfiesExactly(
                text -> Assertions.assertThat(text).contains("Steve tried to join"),
                text -> Assertions.assertThat(text).contains("Steve tried to chat", "hello"));
        Assertions.assertThat(this.console()).hasSize(2);
        Assertions.assertThat(this.published).satisfiesExactly(
                packet -> Assertions.assertThat(packet)
                        .isInstanceOf(SyncPacket.JoinAttemptPacket.class),
                packet -> Assertions.assertThat(packet)
                        .isInstanceOf(SyncPacket.ChatAttemptPacket.class));

        // Another instance shows what it is sent, too.
        this.notifications.joinAttemptReceived((SyncPacket.JoinAttemptPacket)
                this.published.get(0), ban);
        this.notifications.chatAttemptReceived((SyncPacket.ChatAttemptPacket)
                this.published.get(1), mute);
        Assertions.assertThat(texts(watcher)).hasSize(4);
    }

    @Test
    void theOtherInstancePathFollowsTheVisibilityItIsHanded() {
        final Punishment ban = this.ban(Visibility.QUIET);

        this.notifications.created(ban, Visibility.SILENT,
                NotificationService.Origin.OTHER_INSTANCE);
        Assertions.assertThat(this.normalStaff.messages()).isEmpty();
        Assertions.assertThat(this.player.messages()).isEmpty();
        Assertions.assertThat(texts(this.silentOnlyStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("[Silent]", "banned"));
        Assertions.assertThat(this.console()).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("[Silent]"));

        this.notifications.created(ban, Visibility.HIDDEN,
                NotificationService.Origin.OTHER_INSTANCE);
        Assertions.assertThat(this.normalStaff.messages()).isEmpty();
        Assertions.assertThat(this.silentOnlyStaff.messages()).hasSize(1);
        Assertions.assertThat(this.console()).hasSize(2).last()
                .satisfies(text -> Assertions.assertThat(text).contains("[Hidden]"));
    }

    private void publicTypes(final String... types) {
        Assertions.assertThat(this.settingsService.change(GlobalScope.INSTANCE,
                Map.of("notifications.public", List.of(types)), Set.of(),
                this.settingsService.version(GlobalScope.INSTANCE), CONSOLE).join())
                .isInstanceOf(AdminResult.Ok.class);
    }

    private Punishment punish(final PunishmentType type, final Victim victim,
            final Actor actor, final Visibility visibility, final @Nullable Scope scope,
            final boolean shadow) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type, victim,
                        actor).reason("xray").scope(scope).shadow(shadow).build(),
                PunishOptions.builder().visibility(visibility).build()).join()).punishment();
    }

    private Punishment punish(final PunishmentType type, final Visibility visibility) {
        return this.punish(type, PlayerVictim.of(STEVE), MODERATOR, visibility, null, false);
    }

    @Test
    void theVictimGetsThePublicLineAndItsOwnNotice() {
        final FakeOnlinePlayer steve = this.join(STEVE, "Steve");
        this.punish(PunishmentType.MUTE, Visibility.NORMAL);

        Assertions.assertThat(texts(steve)).hasSize(2)
                .anySatisfy(text -> Assertions.assertThat(text).contains("Muted", "Staff: Mod"))
                .anySatisfy(text -> Assertions.assertThat(text)
                        .isEqualTo("SakuraBans ...🖉 Steve was muted by Mod (permanent): xray"));
        // The operator got the command reply, not the line.
        Assertions.assertThat(this.platform.online(MOD).orElseThrow().messages()).isEmpty();
        Assertions.assertThat(this.console()).singleElement().satisfies(text ->
                Assertions.assertThat(text).contains("Mod muted Steve"));
    }

    @Test
    void warningsAndKicksHaveTheirOwnPublicLines() {
        this.punish(PunishmentType.WARN, Visibility.NORMAL);
        this.platform.join(STEVE, "Steve", this.home);
        this.punish(PunishmentType.KICK, Visibility.NORMAL);

        Assertions.assertThat(texts(this.player)).hasSize(2)
                .satisfiesExactly(text -> Assertions.assertThat(text)
                                .startsWith("SakuraBans ...🖉 Steve was warned by Mod"),
                        text -> Assertions.assertThat(text)
                                .startsWith("SakuraBans ...🖉 Steve was kicked by Mod"));
    }

    @Test
    void unlistedTypesAreNotAnnouncedButStaffAreStillTold() {
        this.publicTypes("mute");

        this.ban(Visibility.NORMAL);
        Assertions.assertThat(this.player.messages()).isEmpty();
        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("Mod banned Steve"));

        this.punish(PunishmentType.MUTE, Visibility.NORMAL);
        Assertions.assertThat(texts(this.player)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("was muted"));
    }

    @Test
    void anEmptyListTurnsAnnouncementsOffForPunishmentsAndRevocations() {
        this.publicTypes();

        this.revoke(this.ban(Visibility.NORMAL), Visibility.NORMAL);

        Assertions.assertThat(this.player.messages()).isEmpty();
        Assertions.assertThat(texts(this.normalStaff)).hasSize(2);
    }

    @Test
    void silentHiddenAndQuietPunishmentsAreNeverAnnounced() {
        this.revoke(this.ban(Visibility.SILENT), Visibility.QUIET);
        this.revoke(this.ban(Visibility.HIDDEN), Visibility.QUIET);
        this.ban(Visibility.QUIET);

        Assertions.assertThat(this.player.messages()).isEmpty();
        Assertions.assertThat(this.silentOnlyStaff.messages()).hasSize(1);
    }

    @Test
    void automaticPunishmentsAreNotAnnounced() {
        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE),
                Actor.of(ConsoleOperator.INSTANCE, ActorSources.AUTO), Visibility.NORMAL, null,
                false);

        Assertions.assertThat(this.player.messages()).isEmpty();
        Assertions.assertThat(this.normalStaff.messages()).isEmpty();
    }

    @Test
    void shadowMutesAndTheirEndAreNeverAnnounced() {
        final FakeOnlinePlayer muteStaff = this.join("MuteStaff",
                Permissions.notify(PunishmentType.MUTE));
        final Punishment shadow = this.punish(PunishmentType.MUTE, PlayerVictim.of(STEVE),
                MODERATOR, Visibility.NORMAL, null, true);
        this.revoke(shadow, Visibility.NORMAL);

        Assertions.assertThat(this.player.messages()).isEmpty();
        // Staff keep their notice: they are the ones who may know.
        Assertions.assertThat(texts(muteStaff)).hasSize(2);
    }

    @Test
    void normalRevocationsAreAnnouncedWithOrWithoutReason() {
        this.revoke(this.ban(Visibility.QUIET), Visibility.NORMAL);
        this.revoke(this.ban(Visibility.QUIET), Visibility.NORMAL, "appealed");
        final Punishment mute = this.punish(PunishmentType.MUTE, Visibility.QUIET);
        this.revoke(mute, Visibility.NORMAL);
        final Punishment warn = this.punish(PunishmentType.WARN, Visibility.QUIET);
        this.revoke(warn, Visibility.NORMAL, "mistake");

        Assertions.assertThat(texts(this.player)).containsExactly(
                "SakuraBans ...🖉 Steve was unbanned by Mod",
                "SakuraBans ...🖉 Steve was unbanned by Mod: appealed",
                "SakuraBans ...🖉 Steve was unmuted by Mod",
                "SakuraBans ...🖉 A warning of Steve was removed by Mod: mistake");
    }

    @Test
    void silentRevocationsAreNotAnnounced() {
        this.revoke(this.ban(Visibility.QUIET), Visibility.SILENT);
        this.revoke(this.ban(Visibility.QUIET), Visibility.HIDDEN);

        Assertions.assertThat(this.player.messages()).isEmpty();
    }

    @Test
    void anotherServersPunishmentIsAnnouncedHereToo() {
        // This instance is "lobby".
        this.ban(Visibility.QUIET);
        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), MODERATOR, Visibility.NORMAL,
                ServerScope.of("survival"), false);

        Assertions.assertThat(texts(this.normalStaff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("banned"));
        Assertions.assertThat(texts(this.player)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("was banned"));

        this.punish(PunishmentType.WARN, PlayerVictim.of(STEVE), MODERATOR, Visibility.NORMAL,
                ServerScope.of("lobby"), false);
        Assertions.assertThat(texts(this.player)).last()
                .satisfies(text -> Assertions.assertThat(text).contains("was warned"));
    }

    @Test
    void notificationsPublicStillDecidesForAnotherServersPunishment() {
        this.publicTypes("mute");

        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), MODERATOR, Visibility.NORMAL,
                ServerScope.of("survival"), false);

        Assertions.assertThat(this.player.messages()).isEmpty();
    }

    @Test
    void categoriesThisServerIsNotInAreAnnouncedHereToo() {
        Assertions.assertThat(this.settingsService.change(GlobalScope.INSTANCE,
                Map.of("scopes.categories", Map.of("arena", List.of("lobby"), "pit",
                        List.of("survival"))), Set.of(),
                this.settingsService.version(GlobalScope.INSTANCE), CONSOLE).join())
                .isInstanceOf(AdminResult.Ok.class);

        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), MODERATOR, Visibility.NORMAL,
                CategoryScope.of("pit"), false);
        Assertions.assertThat(this.player.messages()).hasSize(1);

        this.punish(PunishmentType.BAN, PlayerVictim.of(STEVE), MODERATOR, Visibility.NORMAL,
                CategoryScope.of("arena"), false);
        Assertions.assertThat(this.player.messages()).hasSize(2);
    }

    @Test
    void addressesAreCensoredInThePublicLineWhateverTheViewerHolds() {
        final FakeOnlinePlayer viewer = this.join("Viewer", Permissions.VIEW_IPS);
        final FakeOnlinePlayer staff = this.join("StaffViewer",
                Permissions.notify(PunishmentType.BAN), Permissions.VIEW_IPS);

        this.punish(PunishmentType.BAN, AddressVictim.of(this.home), MODERATOR,
                Visibility.NORMAL, null, false);

        Assertions.assertThat(texts(this.player)).singleElement().satisfies(text ->
                Assertions.assertThat(text).contains("was banned").doesNotContain("203.0.113.7")
                        .contains("203.0."));
        Assertions.assertThat(texts(viewer)).isEqualTo(texts(this.player));
        // The staff notice still shows it in full to who may.
        Assertions.assertThat(texts(staff)).singleElement()
                .satisfies(text -> Assertions.assertThat(text).contains("203.0.113.7"));
    }

    @Test
    void theOtherInstancePathAnnouncesToPlayersToo() {
        final Punishment ban = this.ban(Visibility.NORMAL);
        this.notifications.created(ban, Visibility.NORMAL,
                NotificationService.Origin.OTHER_INSTANCE);
        this.revoke(ban, Visibility.NORMAL);
        this.notifications.revoked(this.service.query(PunishmentQuery.builder()
                .types(PunishmentType.BAN).build()).join().items().getFirst(),
                Visibility.NORMAL, NotificationService.Origin.OTHER_INSTANCE);

        Assertions.assertThat(texts(this.player)).hasSize(4).satisfiesExactly(
                text -> Assertions.assertThat(text).contains("was banned"),
                text -> Assertions.assertThat(text).contains("was banned"),
                text -> Assertions.assertThat(text).contains("was unbanned"),
                text -> Assertions.assertThat(text).contains("was unbanned"));
    }
}
