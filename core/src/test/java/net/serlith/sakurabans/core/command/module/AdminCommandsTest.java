package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.event.PlayerDenyEvent;
import net.serlith.sakurabans.api.event.PunishmentsRolledBackEvent;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.*;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.enforce.LoginDecision;
import net.serlith.sakurabans.core.message.Formats;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.Lockdown;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.StorageService;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.BuildConstants;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;

/** /lockdown, /staffrollback, /prunehistory and /sb status|reload. */
class AdminCommandsTest extends CommandTest {

    private Punishment punish(final PunishmentType type, final UUID victim) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(type,
                PlayerVictim.of(victim), MODERATOR).duration(Duration.ofDays(1)).build(),
                PunishOptions.defaults()).join()).punishment();
    }

    private LoginDecision join(final UUID uuid, final String name) {
        return this.loginGate.check(new LoginAttempt(uuid, name, this.home, null)).join();
    }

    @Test
    void lockdownsKeepNewPlayersOutUnlessTheyMayBypass() {
        this.run(this.console, "lockdown -r maintenance");
        this.saidLast(this.console, MessageKey.LOCKDOWN_STARTED, "scope", "global");
        Assertions.assertThat(this.published).contains(new SyncPacket.LockdownChangedPacket());

        Assertions.assertThat(this.join(STEVE, "Steve")).isInstanceOfSatisfying(
                LoginDecision.Denied.class, denied -> {
                    Assertions.assertThat(denied.denial())
                            .isEqualTo(PlayerDenyEvent.Denial.LOGIN_LOCKDOWN);
                    Assertions.assertThat(plain(denied.screen())).matches(
                            this.saying(MessageKey.SCREEN_LOCKDOWN, "reason", "maintenance"));
                });
        // Allow-listed accounts pass, and so does anyone with the bypass (here online).
        this.allowList.allow(ALEX, CONSOLE, null).join();
        Assertions.assertThat(this.join(ALEX, "Alex")).isInstanceOf(LoginDecision.Allowed.class);
        this.platform.join(MOD, "Mod", this.home).grant(Permissions.LOCKDOWN_BYPASS);
        Assertions.assertThat(this.join(MOD, "Mod")).isInstanceOf(LoginDecision.Allowed.class);

        this.run(this.console, "lockdown status");
        this.said(this.console, MessageKey.LOCKDOWN_STATUS_HEADER, "count", 1);
        this.said(this.console, MessageKey.LOCKDOWN_STATUS_ENTRY, "reason", "maintenance");
        this.run(this.console, "lockdown end");
        this.saidLast(this.console, MessageKey.LOCKDOWN_ENDED);
        Assertions.assertThat(this.join(STEVE, "Steve")).isInstanceOf(
                LoginDecision.Allowed.class);
        this.run(this.console, "lockdown end");
        this.saidLast(this.console, MessageKey.LOCKDOWN_NOT_FOUND);
    }

    @Test
    void lockdownsOfOtherServersAndEndedOnesLetPlayersIn() {
        this.run(this.console, "lockdown --server survival");
        Assertions.assertThat(this.join(STEVE, "Steve")).isInstanceOf(
                LoginDecision.Allowed.class);
        this.run(this.console, "lockdown --server lobby -d 1h");
        Assertions.assertThat(this.join(STEVE, "Steve")).isInstanceOf(
                LoginDecision.Denied.class);
        this.now.set(this.now.get().plus(Duration.ofHours(2)));
        Assertions.assertThat(this.join(STEVE, "Steve")).isInstanceOf(
                LoginDecision.Allowed.class);
        Assertions.assertThat(this.lockdowns.reload().thenApply(ignored ->
                this.lockdowns.lockdowns()).join()).extracting(Lockdown::scope)
                .containsExactly(ServerScope.of("survival"));
    }

    @Test
    void staffRollbacksLiftWhatStaffIssuedSinceThen() {
        this.known(MOD, "Mod");
        final Punishment old = this.punish(PunishmentType.BAN, ALEX);
        this.now.set(this.now.get().plus(Duration.ofHours(3)));
        final Punishment ban = this.punish(PunishmentType.BAN, STEVE);
        final Punishment mute = this.punish(PunishmentType.MUTE, STEVE);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(mute.id()),
                MODERATOR).build()).join();

        this.run(this.console, "staffrollback Mod 1h");
        this.saidLast(this.console, MessageKey.ROLLBACK_CONFIRM, "count", 1);
        Assertions.assertThat(this.service.byId(ban.id()).join().orElseThrow().end()).isEmpty();
        this.run(this.console, "staffrollback Mod 1h --confirm -r compromised account");
        this.saidLast(this.console, MessageKey.ROLLBACK_DONE, "count", 1);
        Assertions.assertThat(this.service.byId(ban.id()).join().orElseThrow().end())
                .hasValueSatisfying(end -> {
                    Assertions.assertThat(end.kind()).isEqualTo(EndKind.ROLLED_BACK);
                    Assertions.assertThat(end.reason()).contains("compromised account");
                });
        Assertions.assertThat(this.service.byId(old.id()).join().orElseThrow().end()).isEmpty();
        Assertions.assertThat(this.events(PunishmentsRolledBackEvent.class)).singleElement()
                .satisfies(event -> Assertions.assertThat(event.punishments())
                        .extracting(Punishment::id).containsExactly(ban.id()));
        Assertions.assertThat(this.published).filteredOn(
                SyncPacket.PunishmentsEndedPacket.class::isInstance).hasSize(1);

        this.run(this.console, "staffrollback Mod 1h");
        this.saidLast(this.console, MessageKey.ROLLBACK_NONE);
    }

    @Test
    void historiesArePrunedOfEndedPunishmentsOnly() {
        this.known(STEVE, "Steve");
        final Punishment active = this.punish(PunishmentType.BAN, STEVE);
        final Punishment ended = this.punish(PunishmentType.MUTE, STEVE);
        this.service.revoke(RevocationRequest.builder(RevocationTarget.ById.of(ended.id()),
                MODERATOR).build()).join();

        this.run(this.console, "prunehistory Steve");
        this.saidLast(this.console, MessageKey.PRUNE_CONFIRM, "count", 1);
        this.run(this.console, "prunehistory Steve --confirm");
        this.saidLast(this.console, MessageKey.PRUNE_DONE, "count", 1, "total", 1);
        Assertions.assertThat(this.service.query(PunishmentQuery.builder().build()).join()
                .items()).extracting(Punishment::id).containsExactly(active.id());
        this.run(this.console, "prunehistory Steve");
        this.saidLast(this.console, MessageKey.PRUNE_NONE);
    }

    @Test
    void statusAndReload() {
        this.punish(PunishmentType.BAN, STEVE);
        this.registry.start().join();
        this.run(this.console, "sb status");
        final List<String> texts = this.console.texts();
        final StorageService.Pool pool = this.storage.pool();
        Assertions.assertThat(pool.total()).isPositive().isEqualTo(pool.active() + pool.idle());
        Assertions.assertThat(texts.get(texts.size() - 3)).matches(this.saying(
                MessageKey.STATUS_BODY, "storage", "H2", "active", 1, "server", "lobby",
                "pool_total", pool.total(), "pool_waiting", 0));
        Assertions.assertThat(texts.get(texts.size() - 2))
                .matches(this.saying(MessageKey.STATUS_INSTANCES, "count", 1));
        Assertions.assertThat(texts.getLast()).matches(this.saying(MessageKey.STATUS_INSTANCE,
                "name", "lobby", "platform", "paper", "version", BuildConstants.VERSION, "seen",
                new Formats(this.messages, this.config).instant(this.now.get(), Locale.US)));

        this.run(this.console, "sb reload");
        this.saidLast(this.console, MessageKey.RELOAD_DONE);
        final FakeCommandActor player = FakeCommandActor.player(ALEX, "Alex");
        this.run(player, "sb reload");
        this.neverSaid(player, MessageKey.RELOAD_DONE);
    }

    @Test
    void reloadTellsTheSenderWhatIsWrongWithTheLanguageFiles() throws Exception {
        final Path english = this.dir.resolve("lang/en_US.yml");
        final String shipped = Files.readString(english);
        Files.writeString(english, shipped + "operator: [unclosed\n");

        this.run(this.console, "sb reload");

        final List<String> texts = this.console.texts();
        final int done = IntStream.range(0, texts.size())
                .filter(i -> this.saying(MessageKey.RELOAD_DONE).test(texts.get(i)))
                .findFirst().orElseThrow();
        Assertions.assertThat(texts.subList(done + 1, texts.size()))
                .as("after the Reloaded line")
                .anyMatch(text -> this.saying(MessageKey.RELOAD_MESSAGES_PROBLEM).test(text)
                        && text.contains("lang/en_US.yml") && text.contains("line ")
                        && text.contains("the file is ignored"));

        Files.writeString(english, shipped);
        this.console.clear();
        this.run(this.console, "sb reload");
        this.neverSaid(this.console, MessageKey.RELOAD_MESSAGES_PROBLEM);
    }

    @Test
    void pruningPlayersTakesTheirEndedIpPunishmentsToo() {
        this.known(STEVE, "Steve");
        final Punishment ipBan = ((PunishResult.Success) this.service.punish(
                DraftPunishment.builder(PunishmentType.BAN,
                        CompositeVictim.of(STEVE, this.home), MODERATOR).build(),
                PunishOptions.defaults()).join()).punishment();
        final Punishment address = ((PunishResult.Success) this.service.punish(
                DraftPunishment.builder(PunishmentType.MUTE, AddressVictim.of(this.home),
                        MODERATOR).build(), PunishOptions.defaults()).join()).punishment();
        for (final Punishment ended : List.of(ipBan, address)) {
            this.service.revoke(RevocationRequest.builder(
                    RevocationTarget.ById.of(ended.id()), MODERATOR).build()).join();
        }

        this.run(this.console, "prunehistory Steve");
        this.saidLast(this.console, MessageKey.PRUNE_CONFIRM, "count", 1);
        this.run(this.console, "prunehistory Steve --confirm");
        this.saidLast(this.console, MessageKey.PRUNE_DONE, "count", 1, "total", 1);
        // The address's own punishment is another victim's: pruning the address takes it.
        Assertions.assertThat(this.service.query(PunishmentQuery.builder().build()).join()
                .items()).extracting(Punishment::id).containsExactly(address.id());
        this.run(this.console, "prunehistory 203.0.113.7");
        this.saidLast(this.console, MessageKey.PRUNE_CONFIRM, "count", 1);
    }
}
