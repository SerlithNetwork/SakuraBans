package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.command.PunishFlags;
import net.serlith.sakurabans.core.configuration.ReloadResult;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;

class PunishCommandsTest extends CommandTest {

    @BeforeEach
    void steve() {
        this.known(STEVE, "Steve");
    }

    private List<Punishment> all() {
        return this.service.query(PunishmentQuery.builder().pageSize(100).build()).join()
                .items();
    }

    private Punishment only() {
        return Assertions.assertThat(this.all()).singleElement().actual();
    }

    @Test
    void bansWithDurationReasonAndReply() {
        final FakeOnlinePlayer online = this.platform.join(STEVE, "Steve", this.home);

        this.run(this.console, "ban Steve -d 7d -r griefing at spawn");

        final Punishment ban = this.only();
        Assertions.assertThat(ban.victim()).isEqualTo(PlayerVictim.of(STEVE));
        Assertions.assertThat(ban.reason()).isEqualTo("griefing at spawn");
        Assertions.assertThat(ban.expiresAt()).contains(this.now.get().plus(Duration.ofDays(7)));
        Assertions.assertThat(ban.operator()).isEqualTo(ConsoleOperator.INSTANCE);
        Assertions.assertThat(ban.source()).isEqualTo("console");
        Assertions.assertThat(this.console.last()).contains("Banned Steve", "griefing at spawn");
        Assertions.assertThat(online.disconnectReason()).isPresent();
    }

    @Test
    void tempbanNeedsDurationAndOnlyTheTemporaryPermission() {
        final FakeCommandActor helper = FakeCommandActor.player(MOD, "Helper",
                Permissions.temporary(PunishmentType.BAN));

        this.run(helper, "ban Steve -r spam");
        Assertions.assertThat(helper.last()).contains("don't have permission");
        this.run(helper, "tempban Steve 1h -r spam");

        Assertions.assertThat(this.only().expiresAt()).isPresent();
        Assertions.assertThat(this.only().operator()).isEqualTo(PlayerOperator.of(MOD, "Helper"));
    }

    @Test
    void theReasonFlagTakesTheRestOfTheLine() {
        this.run(this.console, "ban Steve -d 3d -s -r griefing -o at spawn");

        Assertions.assertThat(this.all()).singleElement().satisfies(ban -> {
            Assertions.assertThat(ban.reason()).isEqualTo("griefing -o at spawn");
            Assertions.assertThat(this.announced(ban)).isEqualTo(Visibility.SILENT);
        });
        this.run(this.console, "ban Alex griefing");
        // A bare word is neither a flag nor a reason: Cloud shows the usage.
        Assertions.assertThat(this.console.last()).contains("Usage: /ban <target>");
    }

    @Test
    void eachFlagNeedsItsOwnPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.MUTE));

        for (final String flag : List.of("-s", "--hide", "-o", "--skip", "-I", "--shadow")) {
            mod.clear();
            this.run(mod, "mute Steve " + flag + " -r spam");
            Assertions.assertThat(mod.last()).as(flag).contains("You can't use the flag");
        }
        Assertions.assertThat(this.all()).isEmpty();

        mod.grant(Permissions.flag(PunishmentType.MUTE, PunishFlags.SILENT));
        this.run(mod, "mute Steve -s -r spam");
        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.SILENT);
    }

    @Test
    void theShadowFlagMakesShadowMutes() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.MUTE),
                Permissions.punish(PunishmentType.BAN),
                Permissions.flag(PunishmentType.MUTE, PunishFlags.SHADOW));

        this.run(mod, "ban Steve --shadow -r spam");
        Assertions.assertThat(mod.last()).contains("Unknown flag");
        this.run(mod, "mute Steve -r spam");
        Assertions.assertThat(this.only().shadow()).isFalse();
        this.run(this.console, "unmute Steve");

        this.run(mod, "mute Steve --shadow -r spam");
        Assertions.assertThat(this.all()).filteredOn(mute -> mute.end().isEmpty())
                .singleElement().satisfies(mute -> Assertions.assertThat(mute.shadow()).isTrue());
        this.known(ALEX, "Alex");
        this.run(this.console, "tempmute Alex 1h --shadow -r spam");
        Assertions.assertThat(this.all()).filteredOn(mute ->
                mute.victim().equals(PlayerVictim.of(ALEX))).singleElement()
                .satisfies(mute -> Assertions.assertThat(mute.shadow()).isTrue());
    }

    @Test
    void silentPunishmentsOnlyReachSilentStaff() {
        final FakeOnlinePlayer normal = this.platform.join(ALEX, "Alex",
                InetAddresses.parseLiteral("198.51.100.1")
                        .orElseThrow()).grant(Permissions.notify(PunishmentType.BAN));

        this.run(this.console, "ban Steve -s -r xray");

        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.SILENT);
        Assertions.assertThat(normal.messages()).isEmpty();
        this.run(this.console, "unban Steve");
        this.run(this.console, "ban Steve --hide -r xray");
        Assertions.assertThat(this.announced(this.service.query(PunishmentQuery.builder()
                .activeOnly(true).build()).join().items().getFirst()))
                .isEqualTo(Visibility.HIDDEN);
    }

    @Test
    void theSenderFlagIsForTheConsoleOnly() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.WARN));
        this.run(mod, "warn Steve --sender Discord -r spam");
        Assertions.assertThat(mod.last()).contains("You can't use the flag");

        this.run(this.console, "warn Steve --sender Discord -r spam");
        Assertions.assertThat(this.only().operator()).isEqualTo(CustomOperator.of("Discord", null));

        this.console.clear();
        this.run(this.console, "warn Steve --sender-uuid " + MOD + " -r again");
        Assertions.assertThat(this.console.last()).contains("--sender-uuid needs --sender");
        this.run(this.console, "warn Steve --sender Mod --sender-uuid " + MOD + " -r again");
        Assertions.assertThat(this.all().getFirst().operator())
                .isEqualTo(PlayerOperator.of(MOD, "Mod"));
    }

    @Test
    void reasonsAreRequiredWhenConfigured() {
        // The default config requires none; PunishmentRulesTest covers REASON_REQUIRED itself.
        this.run(this.console, "kick Steve");

        Assertions.assertThat(this.only().reason()).isEqualTo("No reason specified");
    }

    @Test
    void ipVariantsTakeTheLastAddress() {
        this.run(this.console, "ipban Steve -r evading");
        Assertions.assertThat(this.only().victim()).isEqualTo(CompositeVictim.of(STEVE, this.home));

        this.run(this.console, "mute 203.0.113.7 -r spam");
        Assertions.assertThat(this.all().getFirst().victim())
                .isEqualTo(AddressVictim.of(this.home));

        this.console.clear();
        this.run(this.console, "ban 10.0.0.0/8 -r spam");
        Assertions.assertThat(this.console.last()).contains("Banned 10.0.0.0/8");
    }

    @Test
    void scopesComeFromFlagsAndConflictsAreReported() {
        this.run(this.console, "ban Steve --server survival -r hacking");
        Assertions.assertThat(this.only().scope()).isEqualTo(ServerScope.of("survival"));

        this.console.clear();
        this.run(this.console, "ban Steve --server survival -r hacking");
        Assertions.assertThat(this.console.last()).contains("already has an active ban");
        this.run(this.console, "ban Steve --server survival -o -r hacking");
        Assertions.assertThat(this.all()).hasSize(2);
    }

    @Test
    void overrideSaysWhichPunishmentItReplacedAndIfLongerHasItsOwnRefusal() {
        this.run(this.console, "ban Steve -d 7d -r hacking");
        final String first = this.only().displayId();
        this.console.clear();

        this.run(this.console, "ban Steve -d 1d --if-longer -r hacking");
        Assertions.assertThat(this.console.last()).contains("isn't longer")
                .doesNotContain("Use -o");

        this.run(this.console, "ban Steve -d 30d --if-longer -r hacking");
        Assertions.assertThat(this.console.last()).contains("Banned Steve",
                "(replaced #" + first + ")");

        this.run(this.console, "ban Steve -d 1d -r hacking");
        Assertions.assertThat(this.console.last()).contains("Use -o to replace it");
    }

    @Test
    void cooldownSaysHowLongToWait() throws IOException {
        Files.writeString(this.dir.resolve("limits.yml"),
                """
                console-cooldown: 5m
                groups: {}
                """);
        Assertions.assertThat(this.config.reload()).isInstanceOf(ReloadResult.Reloaded.class);

        this.run(this.console, "mute Steve -r spam");
        this.now.set(this.now.get().plus(Duration.ofSeconds(30)));
        this.run(this.console, "mute Steve -r spam");

        Assertions.assertThat(this.console.last())
                .contains("Wait 4 minutes and 30 seconds before punishing again");
    }

    @Test
    void remoteConsoleIsTheConsoleWithItsOwnSource() {
        final FakeCommandActor rcon = FakeCommandActor.theRemoteConsole();

        this.run(rcon, "ban Steve --sender Bot -r griefing");
        Assertions.assertThat(this.only().source()).isEqualTo("console");
        this.run(rcon, "mute Steve -r spam");
        final Punishment mute = this.all().stream()
                .filter(punishment -> punishment.type() == PunishmentType.MUTE)
                .findFirst().orElseThrow();

        Assertions.assertThat(mute.operator()).isEqualTo(ConsoleOperator.INSTANCE);
        Assertions.assertThat(mute.source()).isEqualTo("rcon");
        this.run(rcon, "sakurabans audit");
        Assertions.assertThat(String.join("\n", rcon.texts()))
                .contains("by Console (remote console)");
    }

    @Test
    void kickShowsItsIdLikeTheOtherReplies() {
        this.run(this.console, "kick Steve -r being rude");

        Assertions.assertThat(this.console.last()).contains("Kicked Steve: being rude #"
                + this.only().displayId());
    }

    @Test
    void unknownPlayersAndTemplatesAreExplained() {
        this.run(this.console, "ban Nobody");
        Assertions.assertThat(this.console.last()).contains("Nobody is known as Nobody");

        this.run(this.console, "ban Steve --template spam");
        Assertions.assertThat(this.console.last())
                .contains("no template or reason shortcut called spam");

        this.run(this.console, "ban #3 -r spam");
        Assertions.assertThat(this.console.last()).contains("not a punishment id");
    }

    @Test
    void evidenceIsStoredOneOrSeveralTimes() {
        this.run(this.console, "ban Steve -e https://example.com/clip -r xray");
        Assertions.assertThat(this.only().evidence()).extracting(e -> e.ref().uri())
                .containsExactly("https://example.com/clip");

        this.run(this.console, "unban Steve");
        this.run(this.console, "ban Steve --evidence https://example.com/chat/12 -s "
                + "--evidence https://example.com/two -r spam -e kept-in-reason");

        Assertions.assertThat(this.all())
                .filteredOn(p -> p.reason().equals("spam -e kept-in-reason"))
                .singleElement().satisfies(ban -> Assertions.assertThat(ban.evidence())
                        .extracting(e -> e.ref().uri()).containsExactlyInAnyOrder(
                                "https://example.com/chat/12", "https://example.com/two"));
    }

    @Test
    void invalidEvidencePunishesNobody() {
        this.run(this.console, "ban Steve -e nonsense -r xray");

        Assertions.assertThat(this.console.last()).contains("That doesn't work", "nonsense");
        Assertions.assertThat(this.all()).isEmpty();
        this.run(this.console, "ban Steve -e https://example.com/ok -e nonsense -r xray");
        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void theEvidenceFlagNeedsItsPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN));

        this.run(mod, "ban Steve -e https://example.com/clip -r xray");
        Assertions.assertThat(mod.last()).contains("You can't use the flag");
        Assertions.assertThat(this.all()).isEmpty();

        mod.grant(Permissions.flag(PunishmentType.BAN, PunishFlags.EVIDENCE));
        this.run(mod, "ban Steve -e https://example.com/clip -r xray");
        Assertions.assertThat(this.only().evidence()).hasSize(1);
    }
}
