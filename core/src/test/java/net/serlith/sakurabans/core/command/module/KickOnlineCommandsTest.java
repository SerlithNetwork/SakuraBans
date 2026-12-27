package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.LadderRequest;
import net.serlith.sakurabans.api.punish.LadderResult;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.core.admin.InstanceRegistry;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.repository.InstanceRepository;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Instant;
import java.util.List;

/** A kick needs its victim online on a server of the network (C6, LB#91). */
class KickOnlineCommandsTest extends CommandTest {

    private static final String SURVIVAL = "5e1f0000-0000-4000-8000-000000000002";
    private static final InetAddress STEVES =
            InetAddresses.parseLiteral("198.51.100.44").orElseThrow();

    private int audited;

    @BeforeEach
    void steve() {
        this.players.recordConnection(STEVE, "Steve", this.now.get(), STEVES, null).join();
        this.templates.create(TemplateBuilder.preset("rename", PunishmentType.KICK)
                .reason("Change your name").build(), CONSOLE).join();
        this.templates.create(TemplateBuilder.ladder("conduct").reason("Conduct")
                .steps(List.of(TemplateStep.of(TemplateType.KICK, TemplateDuration.open()),
                        TemplateStep.of(TemplateType.WARN, TemplateDuration.open())))
                .build(), CONSOLE).join();
        this.audited = this.count(SakuraTables.AUDIT_LOG);
        this.published.clear();
        this.events.clear();
    }

    /** Steve is on survival, which the registry saw at {@code seen}. */
    private void onSurvival(final Instant seen) {
        new InstanceRepository(this.storage).write(new InstanceRepository.Instance(SURVIVAL,
                "survival", List.of(), "paper", "1", seen, seen, "{}"), Instant.EPOCH).join();
        this.onlinePlayers.add(STEVE, SURVIVAL, seen).join();
    }

    private List<Punishment> all() {
        return this.service.query(PunishmentQuery.builder().pageSize(100).build()).join()
                .items();
    }

    private void nothingHappened() {
        Assertions.assertThat(this.all()).as("stored").isEmpty();
        Assertions.assertThat(this.count(SakuraTables.TEMPLATE_USES)).as("uses").isZero();
        Assertions.assertThat(this.count(SakuraTables.AUDIT_LOG)).as("audited")
                .isEqualTo(this.audited);
        Assertions.assertThat(this.published).as("published").isEmpty();
        Assertions.assertThat(this.events).as("events").isEmpty();
        Assertions.assertThat(this.platform.consoleMessages()).as("announced").isEmpty();
    }

    @Test
    void kicksOfOfflinePlayersAreRefusedAndLeaveNothing() {
        this.run(this.console, "kick Steve -r bye");
        Assertions.assertThat(this.console.texts()).containsExactly(
                this.rendered(MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve"));
        this.nothingHappened();

        // A name nobody resolves is refused as before; a UUID names a player.
        this.run(this.console, "kick Nobody77 -r bye");
        this.saidLast(this.console, MessageKey.COMMAND_UNKNOWN_TARGET, "input", "Nobody77");
        this.run(this.console, "kick " + ALEX + " -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", ALEX);
        this.run(this.console, "kick Steve --ip -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        this.run(this.console, "kick Steve --skip -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        this.nothingHappened();
    }

    @Test
    void playersOnlineHereAreKicked() {
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", STEVES);

        this.run(this.console, "kick Steve -r bye");

        this.saidLast(this.console, MessageKey.PUNISH_KICK, "victim", "Steve", "reason", "bye");
        Assertions.assertThat(steve.disconnectReason()).isPresent();
        Assertions.assertThat(this.all()).singleElement().satisfies(kick ->
                Assertions.assertThat(kick.type()).isEqualTo(PunishmentType.KICK));

        // Gone now: the same command again reaches nobody.
        this.run(this.console, "kick Steve -r again");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        Assertions.assertThat(this.all()).hasSize(1);
    }

    @Test
    void playersOnAnotherLiveServerAreKickedThroughSync() {
        this.onSurvival(this.now.get());

        this.run(this.console, "kick Steve -r bye");

        this.saidLast(this.console, MessageKey.PUNISH_KICK, "victim", "Steve", "reason", "bye");
        final Punishment kick = Assertions.assertThat(this.all()).singleElement().actual();
        Assertions.assertThat(this.published).anySatisfy(packet -> Assertions.assertThat(packet)
                .isInstanceOfSatisfying(SyncPacket.PunishmentEnforcePacket.class, enforce ->
                        Assertions.assertThat(enforce.punishmentId()).isEqualTo(kick.id())));
    }

    @Test
    void rowsOfServersThatAreDownDoNotCount() {
        this.onSurvival(this.now.get().minus(InstanceRegistry.ALIVE).minusSeconds(1));

        this.run(this.console, "kick Steve -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        this.run(this.console, "kick Steve --no-record -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        this.nothingHappened();
    }

    @Test
    void anUnrecordedKickNeedsThePlayerOnlineToo() {
        this.run(this.console, "kick Steve --no-record -r bye");
        Assertions.assertThat(this.console.texts()).containsExactly(
                this.rendered(MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve"));
        // A reason of enforcement.kick-ignored-reasons.
        this.run(this.console, "kick Steve -r Server restarting");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        this.nothingHappened();

        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", STEVES);
        this.run(this.console, "kick Steve --no-record -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_KICK_UNRECORDED, "target", "Steve");
        Assertions.assertThat(steve.disconnectReason()).isPresent();
        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void unrecordedKicksReachPlayersOnAnotherLiveServer() {
        this.onSurvival(this.now.get());

        this.run(this.console, "kick Steve --no-record -r bye");

        this.saidLast(this.console, MessageKey.PUNISH_KICK_UNRECORDED, "target", "Steve");
        Assertions.assertThat(this.published).containsExactly(
                new SyncPacket.PlayerKickedPacket(STEVE, "bye"));
        Assertions.assertThat(this.all()).isEmpty();
    }

    @Test
    void kickTemplatesAndLadderStepsNeedThePlayerOnline() {
        this.run(this.console, "kick Steve -t rename");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        this.run(this.console, "punish Steve conduct");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target", "Steve");
        this.nothingHappened();
        Assertions.assertThat(this.templates.nextStep("conduct", PlayerVictim.of(STEVE)).join())
                .as("the step wasn't taken").hasValue(0);

        this.platform.join(STEVE, "Steve", STEVES);
        this.run(this.console, "punish Steve conduct");
        this.saidLast(this.console, MessageKey.PUNISH_KICK, "victim", "Steve", "reason", "Conduct");
        // The next step is a warning, which an offline player gets.
        this.run(this.console, "punish Steve conduct");
        this.saidLast(this.console, MessageKey.PUNISH_WARN, "victim", "Steve");
        this.platform.join(STEVE, "Steve", STEVES);
        this.run(this.console, "kick Steve -t rename");
        this.saidLast(this.console, MessageKey.PUNISH_KICK, "victim", "Steve", "reason",
                "Change your name");
    }

    @Test
    void theApiRefusesTheSameWay() {
        final DraftPunishment kick = DraftPunishment.builder(PunishmentType.KICK,
                PlayerVictim.of(STEVE), MODERATOR).reason("bye").build();

        Assertions.assertThat(this.service.punish(kick, PunishOptions.defaults()).join())
                .isInstanceOfSatisfying(PunishResult.Failure.class, failure ->
                        Assertions.assertThat(failure.reason())
                                .isEqualTo(PunishResult.Failure.Reason.NOT_ONLINE));
        // Only recording it doesn't make it a kick of somebody.
        Assertions.assertThat(this.service.punish(kick,
                PunishOptions.builder().enforce(false).build()).join())
                .isInstanceOfSatisfying(PunishResult.Failure.class, failure ->
                        Assertions.assertThat(failure.reason())
                                .isEqualTo(PunishResult.Failure.Reason.NOT_ONLINE));
        Assertions.assertThat(this.service.applyLadder(LadderRequest.builder("conduct",
                PlayerVictim.of(STEVE), MODERATOR).build(), PunishOptions.defaults()).join())
                .isInstanceOfSatisfying(LadderResult.Failure.class, failure ->
                        Assertions.assertThat(failure.reason())
                                .isEqualTo(PunishResult.Failure.Reason.NOT_ONLINE));
        Assertions.assertThat(this.service.kickUnrecorded(MODERATOR, STEVE, "bye").join())
                .contains(PunishResult.Failure.Reason.NOT_ONLINE);
        this.nothingHappened();

        this.onSurvival(this.now.get());
        Assertions.assertThat(this.service.punish(kick, PunishOptions.defaults()).join())
                .isInstanceOf(PunishResult.Success.class);
    }

    @Test
    void anAddressOrRangeIsKickedWhenSomebodyWithItIsOnline() {
        this.run(this.console, "kick 198.51.100.44 -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target",
                "198.51.100.44");
        this.run(this.console, "kick \"198.51.100.0/24\" -r bye");
        this.saidLast(this.console, MessageKey.PUNISH_FAILURE_NOT_ONLINE, "target",
                "198.51.100.0/24");
        this.nothingHappened();

        // On another server: by the address their login recorded.
        this.onSurvival(this.now.get());
        this.run(this.console, "kick 198.51.100.44 -r remote");
        this.saidLast(this.console, MessageKey.PUNISH_KICK, "victim", "198.51.100.44", "reason",
                "remote");

        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", STEVES);
        this.run(this.console, "kick \"198.51.100.0/24\" -r range");
        this.saidLast(this.console, MessageKey.PUNISH_KICK, "reason", "range");
        Assertions.assertThat(steve.disconnectReason()).isPresent();
    }
}
