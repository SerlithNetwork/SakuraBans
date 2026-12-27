package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

/** The quiet visibility level, --server-origin and the kicks that leave no record. */
class QuietAndKickCommandsTest extends CommandTest {

    private FakeOnlinePlayer staff;

    @Override
    protected String configYaml() {
        return "enforcement:\n  kick-ignored-reasons: [restarting]\n";
    }

    @BeforeEach
    void staffAndSteve() {
        this.known(STEVE, "Steve");
        this.staff = this.platform.join(ALEX, "Alex",
                InetAddresses.parseLiteral("198.51.100.1").orElseThrow())
                .grant(Permissions.notify(PunishmentType.BAN),
                        Permissions.notifySilent(PunishmentType.BAN),
                        Permissions.notify(PunishmentType.KICK));
    }

    private List<Punishment> all() {
        return this.service.query(PunishmentQuery.builder().pageSize(100).build()).join()
                .items();
    }

    private Punishment only() {
        return Assertions.assertThat(this.all()).singleElement().actual();
    }

    @Test
    void quietPunishmentsTellNobodyButAreStoredEnforcedAndListed() {
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.run(this.console, "ban Steve --quiet -r xray");

        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.QUIET);
        Assertions.assertThat(steve.disconnectReason()).isPresent();
        Assertions.assertThat(this.staff.messages()).isEmpty();
        Assertions.assertThat(this.platform.consoleMessages()).isEmpty();
        // Listed in the history and shown by /sb info, which doesn't know how it was announced.
        this.run(this.console, "history Steve");
        Assertions.assertThat(String.join("\n", this.console.texts())).contains("xray");
        final String code = this.only().displayId().substring(
                this.only().displayId().indexOf('/') + 1);
        this.console.clear();
        this.run(this.console, "sb info #" + code);
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("xray").doesNotContainIgnoringCase("visibility")
                .doesNotContainIgnoringCase("quiet");
        // Revoked just as quietly, on request.
        this.run(this.console, "unban Steve --quiet");
        Assertions.assertThat(this.staff.messages()).isEmpty();
        Assertions.assertThat(this.platform.consoleMessages()).isEmpty();
        this.run(this.console, "ban Steve -r again");
        Assertions.assertThat(this.staff.messages()).isNotEmpty();
    }

    @Test
    void hideIsToldToTheConsoleOnlyAndNormalIsToldToStaff() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN), Permissions.revoke(PunishmentType.BAN),
                Permissions.flag(PunishmentType.BAN, "hide"));

        this.run(mod, "ban Steve --hide -r a");
        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.HIDDEN);
        Assertions.assertThat(this.staff.messages()).isEmpty();
        Assertions.assertThat(this.platform.consoleMessages()).singleElement()
                .satisfies(line -> Assertions.assertThat(plain(line)).startsWith(this.prefix())
                        .matches(this.holding(MessageKey.NOTIFY_HIDDEN_TAG))
                        .matches(this.holding(MessageKey.NOTIFY_BAN, "operator", "Mod",
                                "victim", "Steve")));
        this.run(mod, "unban Steve --hide");
        Assertions.assertThat(this.platform.consoleMessages()).hasSize(2).last()
                .satisfies(line -> Assertions.assertThat(plain(line))
                        .matches(this.holding(MessageKey.NOTIFY_HIDDEN_TAG))
                        .matches(this.holding(MessageKey.NOTIFY_UNBAN, "revoker", "Mod",
                                "victim", "Steve")));
        this.run(mod, "ban Steve -r b");
        Assertions.assertThat(this.staff.messages()).hasSize(1);
    }

    @Test
    void capitalLetterFlagIsCloudsSilentFlagNotHide() {
        // There is no -S flag: Cloud matches flag aliases without regard to case, so -S is -s.
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN),
                Permissions.flag(PunishmentType.BAN, "silent"));

        this.run(mod, "ban Steve -S -r a");
        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.SILENT);
        Assertions.assertThat(this.only().reason()).isEqualTo("a");
    }

    @Test
    void theQuietFlagNeedsItsPermissionPerType() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN), Permissions.punish(PunishmentType.MUTE),
                Permissions.flag(PunishmentType.MUTE, "quiet"));

        this.run(mod, "ban Steve --quiet -r spam");
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));
        this.run(mod, "mute Steve --quiet -r spam");

        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.QUIET);
        Assertions.assertThat(this.only().type()).isEqualTo(PunishmentType.MUTE);
    }

    @Test
    void ladderStepsCanBeQuietToo() {
        this.templates.create(TemplateBuilder.ladder("toxicity").reason("Toxic")
                .steps(List.of(TemplateStep.of(TemplateType.BAN, TemplateDuration.permanent())))
                .build(), CONSOLE).join();

        this.run(this.console, "punish Steve toxicity --quiet");

        Assertions.assertThat(this.announced(this.only())).isEqualTo(Visibility.QUIET);
        Assertions.assertThat(this.staff.messages()).isEmpty();
        Assertions.assertThat(this.platform.consoleMessages()).isEmpty();
    }

    @Test
    void anOriginServerOverridesTheStoredOrigin() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN));

        this.run(mod, "ban Steve --server-origin Hub -r a");
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));
        this.run(this.console, "ban Steve --server-origin Hub -r a");

        Assertions.assertThat(this.only().originServer()).contains("hub");
        this.run(this.console, "unban Steve");
        this.run(this.console, "ban Steve -r b");
        Assertions.assertThat(this.all()).extracting(p -> p.originServer().orElse(""))
                .contains("lobby");
    }

    @Test
    void theApiOptionOriginServerIsValidated() {
        final PunishResult result = this.service.punish(DraftPunishment.builder(
                PunishmentType.BAN, PlayerVictim.of(STEVE), MODERATOR).reason("x").build(),
                PunishOptions.builder().originServer("Survival-2").build()).join();

        Assertions.assertThat(((PunishResult.Success) result).punishment().originServer())
                .contains("survival-2");
        Assertions.assertThatThrownBy(() -> PunishOptions.builder().originServer("no good!")
                .build()).hasMessageContaining("originServer");
    }

    @Test
    void noRecordKicksWithoutStoringOrTellingAnyone() {
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.run(this.console, "kick Steve --no-record -r Server shutting down");

        Assertions.assertThat(steve.disconnectReason()).isPresent();
        Assertions.assertThat(plain(steve.disconnectReason().orElseThrow()))
                .matches(this.saying(MessageKey.SCREEN_KICK_UNRECORDED, "victim", "Steve",
                        "reason", "Server shutting down"));
        Assertions.assertThat(this.all()).isEmpty();
        this.saidLast(this.console, MessageKey.PUNISH_KICK_UNRECORDED, "target", "Steve");
        Assertions.assertThat(this.staff.messages()).isEmpty();
        Assertions.assertThat(this.platform.consoleMessages()).isEmpty();
        Assertions.assertThat(this.published).anySatisfy(packet ->
                Assertions.assertThat(packet).isEqualTo(new SyncPacket.PlayerKickedPacket(STEVE,
                        "Server shutting down")));
    }

    @Test
    void noRecordNeedsItsOwnPermissionAndOnlyExistsOnKicks() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.KICK), Permissions.punish(PunishmentType.BAN));

        this.run(mod, "kick Steve --no-record -r x");
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_NO_PERMISSION));
        this.run(mod, "ban Steve --no-record -r x");
        Assertions.assertThat(mod.last()).matches(this.holding(
                MessageKey.COMMAND_CAPTION_ARGUMENT_PARSE_FAILURE_FLAG_UNKNOWN));
        mod.grant("sakurabans.kick.norecord");
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);
        this.run(mod, "kick Steve --no-record -r x");

        Assertions.assertThat(steve.disconnectReason()).isPresent();
        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void ignoredReasonsMatchBySubstringAnyCaseAndLeaveNoRecord() {
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.run(this.console, "kick Steve -r Server RESTARTING in 5 minutes");

        Assertions.assertThat(steve.disconnectReason()).isPresent();
        Assertions.assertThat(this.all()).isEmpty();
        Assertions.assertThat(this.staff.messages()).isEmpty();

        final FakeOnlinePlayer again = this.platform.join(STEVE, "Steve", this.home);
        this.run(this.console, "kick Steve -r being rude");

        Assertions.assertThat(again.disconnectReason()).isPresent();
        Assertions.assertThat(this.only().type()).isEqualTo(PunishmentType.KICK);
        Assertions.assertThat(this.staff.messages()).hasSize(1);
    }

    @Test
    void anUnrecordedKickRefusesWhatItCouldNotKeep() {
        this.run(this.console, "kick Steve --no-record --server lobby -r x");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_UNRECORDED_OPTIONS);
        this.run(this.console, "kick 203.0.113.9 --no-record -r x");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_UNRECORDED_PLAYER);
        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void theApiAlwaysRecordsKicksWhateverTheirReason() {
        this.platform.join(STEVE, "Steve", this.home);
        final PunishResult result = this.service.punish(DraftPunishment.builder(
                PunishmentType.KICK, PlayerVictim.of(STEVE), MODERATOR).reason("afk").build(),
                PunishOptions.defaults()).join();

        Assertions.assertThat(result).isInstanceOf(PunishResult.Success.class);
        Assertions.assertThat(this.only().reason()).isEqualTo("afk");
    }
}
