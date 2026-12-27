package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.command.PunishFlags;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Who hears about a command's punishment or revocation. */
class NotificationRulesCommandsTest extends CommandTest {

    private FakeOnlinePlayer staff;

    @BeforeEach
    void staffAndSteve() {
        this.known(STEVE, "Steve");
        this.staff = this.platform.join(ALEX, "Alex",
                        InetAddresses.parseLiteral("198.51.100.1").orElseThrow())
                .grant(Permissions.notify(PunishmentType.BAN),
                        Permissions.notify(PunishmentType.KICK));
    }

    private static List<String> texts(final FakeOnlinePlayer player) {
        return player.messages().stream().map(ServiceTest::plain).toList();
    }

    private List<String> console() {
        return this.platform.consoleMessages().stream().map(ServiceTest::plain).toList();
    }

    private Punishment active() {
        return this.service.query(PunishmentQuery.builder().activeOnly(true).build()).join()
                .items().getFirst();
    }

    @Test
    void anOperatorWithTheNotifyNodeGetsOnlyTheReply() {
        final UUID admin = UUID.randomUUID();
        final FakeCommandActor actor = FakeCommandActor.player(admin, "Admin",
                Permissions.punish(PunishmentType.BAN), Permissions.revoke(PunishmentType.BAN),
                Permissions.notify(PunishmentType.BAN));

        this.run(actor, "ban Steve -r Griefing");

        Assertions.assertThat(actor.texts()).hasSize(1);
        this.saidLast(actor, MessageKey.PUNISH_BAN, "victim", "Steve", "reason", "Griefing");
        final FakeOnlinePlayer online = this.platform.online(admin).orElseThrow();
        Assertions.assertThat(online.messages()).isEmpty();
        Assertions.assertThat(texts(this.staff)).singleElement()
                .isEqualTo(this.rendered(MessageKey.NOTIFY_BAN, "silent", "", "operator",
                        "Admin", "victim", "Steve", "duration",
                        this.rendered(MessageKey.TIME_PERMANENT), "scope",
                        this.rendered(MessageKey.SCOPE_GLOBAL), "reason", "Griefing"));
        Assertions.assertThat(this.console()).hasSize(1);

        this.run(actor, "unban Steve");
        Assertions.assertThat(actor.texts()).hasSize(2).last()
                .isEqualTo(this.rendered(MessageKey.REVOKE_BAN, "target", "Steve", "count", 1,
                        "revoke_reason_suffix", ""));
        Assertions.assertThat(online.messages()).isEmpty();
        Assertions.assertThat(texts(this.staff)).hasSize(2).last()
                .isEqualTo(this.rendered(MessageKey.NOTIFY_UNBAN, "silent", "", "revoker",
                        "Admin", "victim", "Steve", "revoke_reason_suffix", ""));
    }

    @Test
    void theConsoleGetsTheReplyHereAndTheNoticeElsewhere() {
        this.run(this.console, "ban Steve -r Griefing");

        final Predicate<String> notice = this.holding(MessageKey.NOTIFY_BAN, "operator",
                this.consoleName(), "victim", "Steve");
        Assertions.assertThat(this.console.texts()).hasSize(1);
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "Steve");
        Assertions.assertThat(this.console()).isEmpty();
        Assertions.assertThat(texts(this.staff)).singleElement().matches(notice);

        // The same punishment heard by another instance: its console has had no reply.
        this.syncReceiver().handle(SyncPacket.PunishmentEnforcePacket.of(this.active().id()))
                .join();
        Assertions.assertThat(this.console()).singleElement().matches(notice);
    }

    @Test
    void consoleCommandsOfActionsPrintOnlyTheirReply() {
        // Warning thresholds and template actions run console commands: G4 printed the reply
        // and the notice on the console.
        this.platform.join(STEVE, "Steve", this.home);

        this.run(this.console, "kick Steve -r Three active warnings");

        Assertions.assertThat(this.console.texts()).hasSize(1);
        this.saidLast(this.console, MessageKey.PUNISH_KICK, "victim", "Steve", "reason",
                "Three active warnings");
        Assertions.assertThat(this.console()).isEmpty();
        Assertions.assertThat(texts(this.staff)).singleElement().matches(this.holding(
                MessageKey.NOTIFY_KICK, "operator", this.consoleName(), "victim", "Steve"));
    }

    @Test
    void remoteConsoleCommandsAreStillPrintedOnTheConsole() {
        final FakeCommandActor rcon = FakeCommandActor.theRemoteConsole();

        this.run(rcon, "ban Steve -r Griefing");

        Assertions.assertThat(rcon.texts()).hasSize(1);
        Assertions.assertThat(this.console()).hasSize(1);
        Assertions.assertThat(texts(this.staff)).hasSize(1);
    }

    @Test
    void revocationRepliesAndNoticesShowTheReason() {
        this.run(this.console, "ban Steve -r Griefing");
        this.run(this.console, "unban Steve -r appealed");

        Assertions.assertThat(this.console.last())
                .isEqualTo(this.rendered(MessageKey.REVOKE_BAN, "target", "Steve", "count", 1,
                        "revoke_reason_suffix", this.rendered(
                                MessageKey.REVOKE_REASON_SUFFIX, "revoke_reason", "appealed")));
        Assertions.assertThat(texts(this.staff)).last()
                .isEqualTo(this.rendered(MessageKey.NOTIFY_UNBAN, "silent", "", "revoker",
                        this.consoleName(), "victim", "Steve", "revoke_reason_suffix",
                        this.rendered(MessageKey.NOTIFY_REVOKE_REASON_SUFFIX, "revoke_reason",
                                "appealed")));
    }

    @Test
    void addressesAreCensoredByDefault() {
        Assertions.assertThat(this.config.settings().display().censorIpAddresses()).isTrue();
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN),
                Permissions.flag(PunishmentType.BAN, PunishFlags.IP));

        this.run(mod, "ban 203.0.113.9 -r x");

        this.saidLast(mod, MessageKey.PUNISH_BAN, "victim", "203.*.*.*");
        Assertions.assertThat(texts(this.staff)).singleElement().satisfies(text ->
                Assertions.assertThat(text).contains("203.*.*.*").doesNotContain("113.9"));
        Assertions.assertThat(this.console()).singleElement().satisfies(text ->
                Assertions.assertThat(text).contains("203.0.113.9"));
    }

    @Test
    void ipHistoryIsForTheConsoleOnlyByDefault() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.ALTS_IPHISTORY);

        this.run(mod, "iphistory Steve");
        Assertions.assertThat(mod.texts())
                .containsExactly(this.rendered(MessageKey.RESET_CONSOLE_ONLY));

        this.run(this.console, "iphistory Steve");
        Assertions.assertThat(String.join("\n", this.console.texts())).contains("203.0.113.7");
        final FakeCommandActor rcon = FakeCommandActor.theRemoteConsole();
        this.run(rcon, "iphistory Steve");
        Assertions.assertThat(String.join("\n", rcon.texts())).contains("203.0.113.7");
    }
}
