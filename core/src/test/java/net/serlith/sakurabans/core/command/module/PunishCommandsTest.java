package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.TestConfig;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.command.PunishFlags;
import net.serlith.sakurabans.core.configuration.ReloadResult;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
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
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "Steve", "reason",
                "griefing at spawn");
        Assertions.assertThat(online.disconnectReason()).isPresent();
    }

    @Test
    void tempbanNeedsDurationAndOnlyTheTemporaryPermission() {
        final FakeCommandActor helper = FakeCommandActor.player(MOD, "Helper",
                Permissions.temporary(PunishmentType.BAN));

        this.run(helper, "ban Steve -r spam");
        this.saidLast(helper, MessageKey.ERROR_NO_PERMISSION);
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
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_EXCEPTION_INVALID_SYNTAX)).contains("/ban <target>");
    }

    @Test
    void eachFlagNeedsItsOwnPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.MUTE));

        for (final String flag : List.of("-s", "--hide", "-o", "--skip", "-I", "--shadow")) {
            mod.clear();
            this.run(mod, "mute Steve " + flag + " -r spam");
            Assertions.assertThat(mod.last()).as(flag).matches(this.holding(
                    MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));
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
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_UNKNOWN));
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
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));

        this.run(this.console, "warn Steve --sender Discord -r spam");
        Assertions.assertThat(this.only().operator()).isEqualTo(CustomOperator.of("Discord", null));

        this.console.clear();
        this.run(this.console, "warn Steve --sender-uuid " + MOD + " -r again");
        this.saidLast(this.console, MessageKey.COMMAND_SENDER_NEEDS_NAME);
        this.run(this.console, "warn Steve --sender Mod --sender-uuid " + MOD + " -r again");
        Assertions.assertThat(this.all().getFirst().operator())
                .isEqualTo(PlayerOperator.of(MOD, "Mod"));
    }

    @Test
    void reasonsAreRequiredWhenConfigured() {
        // The tests' config requires none; PunishmentRulesTest covers REASON_REQUIRED itself.
        this.platform.join(STEVE, "Steve", this.home);
        this.run(this.console, "kick Steve");

        Assertions.assertThat(this.only().reason()).isEqualTo(TestConfig.DEFAULT_REASON);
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
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "10.0.0.0/8");
    }

    @Test
    void scopesComeFromFlagsAndConflictsAreReported() {
        this.network("survival");
        this.run(this.console, "ban Steve --server survival -r hacking");
        Assertions.assertThat(this.only().scope()).isEqualTo(ServerScope.of("survival"));

        this.console.clear();
        this.run(this.console, "ban Steve --server survival -r hacking");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_ALREADY_PUNISHED, "victim",
                "Steve", "type", this.rendered(MessageKey.TYPE_BAN));
        this.run(this.console, "ban Steve --server survival -o -r hacking");
        Assertions.assertThat(this.all()).hasSize(2);
    }

    @Test
    void overrideSaysWhichPunishmentItReplacedAndIfLongerHasItsOwnRefusal() {
        this.run(this.console, "ban Steve -d 7d -r hacking");
        final String first = this.only().displayId();
        this.console.clear();

        this.run(this.console, "ban Steve -d 1d --if-longer -r hacking");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_LONGER, "victim", "Steve");

        this.run(this.console, "ban Steve -d 30d --if-longer -r hacking");
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "Steve", "replaced",
                this.rendered(MessageKey.PUNISH_REPLACED, "display_id", first));

        this.run(this.console, "ban Steve -d 1d -r hacking");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_ALREADY_PUNISHED, "victim",
                "Steve");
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

        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_COOLDOWN, "remaining",
                this.lasting(Duration.ofSeconds(270)));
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
        this.said(rcon, MessageKey.AUDIT_ENTRY, "actor", this.consoleName(), "source",
                this.rendered(MessageKey.SOURCE_RCON));
    }

    @Test
    void kickShowsItsIdLikeTheOtherReplies() {
        this.platform.join(STEVE, "Steve", this.home);
        this.run(this.console, "kick Steve -r being rude");

        this.saidLast(this.console, MessageKey.PUNISH_KICK, "victim", "Steve", "reason",
                "being rude", "display_id", this.only().displayId());
    }

    @Test
    void unknownPlayersAndTemplatesAreExplained() {
        this.run(this.console, "ban Nobody");
        this.saidLast(this.console, MessageKey.COMMAND_UNKNOWN_TARGET, "input", "Nobody");

        this.run(this.console, "ban Steve --template spam");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NO_TEMPLATE, "name", "spam");

        this.run(this.console, "ban #3 -r spam");
        this.saidLast(this.console, MessageKey.COMMAND_ID_NOT_ALLOWED);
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

        this.saidLast(this.console, MessageKey.COMMAND_INVALID);
        Assertions.assertThat(this.console.last()).contains("nonsense");
        Assertions.assertThat(this.all()).isEmpty();
        this.run(this.console, "ban Steve -e https://example.com/ok -e nonsense -r xray");
        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void theEvidenceFlagNeedsItsPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN));

        this.run(mod, "ban Steve -e https://example.com/clip -r xray");
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));
        Assertions.assertThat(this.all()).isEmpty();

        mod.grant(Permissions.flag(PunishmentType.BAN, PunishFlags.EVIDENCE));
        this.run(mod, "ban Steve -e https://example.com/clip -r xray");
        Assertions.assertThat(this.only().evidence()).hasSize(1);
    }

    @Test
    void temporaryPermissionAloneAllowsTheTempCommands() {
        // Not the moderator of the fixture, who is online with every staff permission.
        final java.util.UUID uuid =
                java.util.UUID.fromString("7c1f3f0e-6f0c-4f5e-9f43-2b1d7b0a9c11");
        final FakeCommandActor helper = FakeCommandActor.player(uuid, "Helper",
                Permissions.temporary(PunishmentType.BAN),
                Permissions.temporary(PunishmentType.MUTE));

        this.run(helper, "tempban Steve 1h -r spam");
        this.saidLast(helper, MessageKey.PUNISH_BAN, "victim", "Steve");
        this.run(helper, "tempmute Steve 1h -r spam");
        this.saidLast(helper, MessageKey.PUNISH_MUTE, "victim", "Steve");
        Assertions.assertThat(this.all()).hasSize(2).allSatisfy(punishment ->
                Assertions.assertThat(punishment.expiresAt()).isPresent());

        this.known(ALEX, "Alex");
        this.run(helper, "ban Alex -d 1h -r spam");
        this.saidLast(helper, MessageKey.ERROR_NO_PERMISSION);
        Assertions.assertThat(this.all()).hasSize(2);
    }

    @Test
    void durationsOverThousandYearsAreRefused() {
        this.run(this.console, "tempban Steve 106751991166d -r x");
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_SAKURABANS_DURATION, "input", "106751991166d"));
        this.run(this.console, "tempban Steve 100000000d -r x");
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_SAKURABANS_DURATION, "input", "100000000d"));
        this.run(this.console, "ban Steve -d 1001y -r x");
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_SAKURABANS_DURATION, "input", "1001y"));
        Assertions.assertThat(this.all()).isEmpty();

        this.run(this.console, "tempban Steve 1000y -r x");
        Assertions.assertThat(this.only().expiresAt())
                .contains(this.now.get().plus(Duration.ofDays(365_000)));
    }

    @Test
    void malformedOrUnknownScopesPunishNobody() {
        for (final String flag : new String[] {"--server \"a:b\"", "--server " + "x".repeat(65),
                "--category \"a:b\"", "--server \"\""}) {
            this.console.clear();
            this.run(this.console, "ban Steve " + flag + " -r x");
            Assertions.assertThat(this.console.last()).as(flag)
                    .matches(this.saying(MessageKey.COMMAND_SCOPE_INVALID_NAME));
        }
        this.run(this.console, "ban Steve --server \"a:b\" -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_INVALID_NAME, "input", "a:b");
        // In quotes a good name is still that name.
        this.platform.join(STEVE, "Steve", this.home);
        this.run(this.console, "kick Steve --server \"lobby\" -r x");
        Assertions.assertThat(this.only().scope()).isEqualTo(ServerScope.of("lobby"));
        this.run(this.console, "sb delete " + this.only().id() + " --confirm");
        this.run(this.console, "sb delete " + this.only().id() + " --confirm");

        this.run(this.console, "ban Steve --server nowhere -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER, "input", "nowhere");
        this.run(this.console, "ban Steve --category nothing -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_CATEGORY, "input", "nothing");
        this.run(this.console, "ban Steve --scope server:nowhere -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER, "input", "nowhere");
        this.run(this.console, "ban Steve --scope category:nothing -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_CATEGORY, "input", "nothing");
        this.run(this.console, "tempmute Steve 1h --server nowhere -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER, "input", "nowhere");
        this.run(this.console, "warn Steve -g --server nowhere -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER, "input", "nowhere");
        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void scopesAreKnownFromThisServerOrTheRegistry() {
        // This server's own name (server.name: lobby), in any case.
        this.run(this.console, "ban Steve --server LOBBY -r x");
        Assertions.assertThat(this.only().scope()).isEqualTo(ServerScope.of("lobby"));
        this.run(this.console, "mute Steve --scope local -r x");
        Assertions.assertThat(this.all()).hasSize(2);

        this.run(this.console, "warn Steve --server survival -r x");
        this.saidLast(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER, "input", "survival");
        this.network("survival");
        this.run(this.console, "warn Steve --server survival -r x");
        this.run(this.console, "warn Steve --scope server:survival -r y");
        this.run(this.console, "warn Steve --category survival-games -r z");
        this.run(this.console, "warn Steve --scope category:survival-games -r z");
        Assertions.assertThat(this.all()).hasSize(6);

        // Lifting keeps taking what no server has: old punishments stay reachable.
        this.console.clear();
        this.run(this.console, "unban Steve --scope server:nowhere");
        this.neverSaid(this.console, MessageKey.COMMAND_SCOPE_UNKNOWN_SERVER);
    }

    @Test
    void rangesOfOneAddressAreRefused() {
        this.run(this.console, "ban 203.0.113.9/32 -r x");
        this.saidLast(this.console, MessageKey.COMMAND_RANGE_SINGLE_ADDRESS, "input",
                "203.0.113.9/32", "address", "203.0.113.9");
        this.run(this.console, "ipmute \"2001:db8::1/128\" -r x");
        this.saidLast(this.console, MessageKey.COMMAND_RANGE_SINGLE_ADDRESS, "address",
                "2001:db8:0:0:0:0:0:1");
        Assertions.assertThat(this.all()).isEmpty();

        this.run(this.console, "ban 203.0.113.0/31 -r x");
        Assertions.assertThat(this.only().victim()).isInstanceOf(AddressRangeVictim.class);
        // Looking up and lifting still take the form.
        this.console.clear();
        this.run(this.console, "unban 203.0.113.9/32");
        this.neverSaid(this.console, MessageKey.COMMAND_RANGE_SINGLE_ADDRESS);
    }

    @Test
    void overrideAndIfLongerTogetherAreRefused() {
        this.run(this.console, "ban Steve -d 1d -r first");
        for (final String flags : new String[] {"-o -N", "-N -o", "--override --if-longer",
                "--if-longer -o"}) {
            this.console.clear();
            this.run(this.console, "ban Steve -d 7d " + flags + " -r second");
            Assertions.assertThat(this.console.last()).as(flags)
                    .matches(this.saying(MessageKey.COMMAND_OVERRIDE_CONFLICT));
        }
        Assertions.assertThat(this.only().reason()).isEqualTo("first");
    }

    @Test
    void anEmptyQuotedReasonIsNoReason() throws IOException {
        this.run(this.console, "ban Steve -r \"\"");
        Assertions.assertThat(this.only().reason())
                .isEqualTo(this.config.settings().reasons().defaultReason())
                .doesNotContain("\"");

        TestConfig.write(this.dir,
                "server:\n  name: lobby\nreasons:\n  require:\n    mute: true\n");
        Assertions.assertThat(this.config.reload()).isInstanceOf(ReloadResult.Reloaded.class);
        this.run(this.console, "mute Steve -r \"\"");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_REASON_REQUIRED);
        // Quotes around words are still part of the text.
        this.run(this.console, "mute Steve -r \"said\" this");
        Assertions.assertThat(this.all()).filteredOn(p -> p.type() == PunishmentType.MUTE)
                .singleElement().extracting(Punishment::reason).isEqualTo("\"said\" this");
    }

    @Test
    void namesStartingWithDashNeedQuotes() {
        final java.util.UUID dashed =
                java.util.UUID.fromString("5d2b7a44-0a52-4f0b-b1f8-0c7a6d3e2f10");
        this.known(dashed, "-D_dash");

        for (final String line : new String[] {"ban -D_dash -r x", "ban -D_dash",
                "tempban -D_dash 1h -r x", "mute -D_dash -s -r x", "unban -D_dash",
                "checkban -D_dash", "punish -D_dash misconduct"}) {
            this.console.clear();
            this.run(this.console, line);
            Assertions.assertThat(this.console.last()).as(line).matches(this.holding(
                    MessageKey.COMMAND_CAPTION_SAKURABANS_TARGET_DASH, "input", "-D_dash"));
        }
        // A flag's short name where the target belongs is the same refusal, never a flag.
        this.run(this.console, "ban -s Steve -r x");
        Assertions.assertThat(this.console.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_SAKURABANS_TARGET_DASH, "input", "-s"));
        Assertions.assertThat(this.all()).isEmpty();

        this.run(this.console, "ban \"-D_dash\" -r x");
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "-D_dash");
        Assertions.assertThat(this.only().victim()).isEqualTo(PlayerVictim.of(dashed));
        this.run(this.console, "unban \"-D_dash\"");
        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "-D_dash");
    }

    @Test
    void namesWithDotsAndDashesAreTargets() {
        final java.util.UUID dotted =
                java.util.UUID.fromString("5d2b7a44-0a52-4f0b-b1f8-0c7a6d3e2f11");
        this.known(dotted, ".D_dot");
        this.known(ALEX, "D-dash");

        this.run(this.console, "ban .D_dot -r x");
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", ".D_dot");
        this.run(this.console, "mute D-dash -r x");
        this.saidLast(this.console, MessageKey.PUNISH_MUTE, "victim", "D-dash");
        this.run(this.console, "unban .D_dot");
        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", ".D_dot");
    }

    @Test
    void shortenedBansSayWhatWasAsked() throws IOException {
        Files.writeString(this.dir.resolve("limits.yml"),
                """
                reduce-to-limit: true
                groups:
                  helper:
                    permission: sakurabans.group.helper
                    max-duration: {ban: 1h}
                """);
        Assertions.assertThat(this.config.reload()).isInstanceOf(ReloadResult.Reloaded.class);
        final java.util.UUID uuid =
                java.util.UUID.fromString("7c1f3f0e-6f0c-4f5e-9f43-2b1d7b0a9c12");
        final FakeCommandActor helper = FakeCommandActor.player(uuid, "Helper",
                Permissions.punish(PunishmentType.BAN), Permissions.flag(PunishmentType.BAN,
                        PunishFlags.OVERRIDE), "sakurabans.group.helper");

        this.run(helper, "ban Steve -d 2h -r x");
        final String hour = this.lasting(Duration.ofHours(1));
        final String hours = this.lasting(Duration.ofHours(2));
        this.saidLast(helper, MessageKey.PUNISH_BAN, "victim", "Steve", "duration", hour,
                "shortened", this.rendered(MessageKey.PUNISH_SHORTENED, "asked", hours,
                        "duration", hour));
        this.run(helper, "ban Steve -o -r x");
        this.saidLast(helper, MessageKey.PUNISH_BAN, "shortened", this.rendered(
                MessageKey.PUNISH_SHORTENED, "asked", this.rendered(MessageKey.TIME_PERMANENT),
                "duration", hour));
        this.run(helper, "ban Steve -d 30m -o -r x");
        this.saidLast(helper, MessageKey.PUNISH_BAN, "victim", "Steve", "duration",
                this.lasting(Duration.ofMinutes(30)), "shortened", "");
        // The console has no limit.
        this.run(this.console, "ban Steve -d 2h -o -r x");
        this.saidLast(this.console, MessageKey.PUNISH_BAN, "victim", "Steve", "duration", hours,
                "shortened", "");
    }
}
