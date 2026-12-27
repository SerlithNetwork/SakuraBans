package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.EndKind;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RevokeCommandsTest extends CommandTest {

    @BeforeEach
    void steve() {
        this.known(STEVE, "Steve");
    }

    private long active(final PunishmentType type) {
        return this.service.count(PunishmentQuery.builder().types(type).activeOnly(true).build())
                .join();
    }

    @Test
    void unbanEndsPlayerAndAddressBansOfTheAccount() {
        this.network("survival");
        this.run(this.console, "ban Steve -r one");
        this.run(this.console, "ipban Steve --server survival -r two");

        this.run(this.console, "unban Steve -r appealed");

        Assertions.assertThat(this.active(PunishmentType.BAN)).isZero();
        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "Steve", "count", 2);
    }

    @Test
    void pardonIsUnbanUnderVanillasName() {
        this.run(this.console, "ban Steve -r one");

        this.run(this.console, "pardon Steve -r appealed");

        Assertions.assertThat(this.active(PunishmentType.BAN)).isZero();
        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "Steve", "count", 1);
    }

    @Test
    void unwarnRemovesOnlyTheNewestWarning() {
        this.run(this.console, "warn Steve -r one");
        this.run(this.console, "warn Steve -r two");

        this.run(this.console, "unwarn Steve");

        Assertions.assertThat(this.active(PunishmentType.WARN)).isOne();
        Assertions.assertThat(this.service.query(PunishmentQuery.builder()
                        .types(PunishmentType.WARN).activeOnly(true).build())
                .join().items().getFirst().reason()).isEqualTo("one");
    }

    @Test
    void byIdChecksTheType() {
        this.run(this.console, "mute Steve -r spam");
        final Punishment mute = this.service.query(PunishmentQuery.builder().build()).join()
                .items().getFirst();

        this.run(this.console, "unban #" + mute.id());
        this.saidLast(this.console, MessageKey.REVOKE_FAILURE_WRONG_TYPE, "type",
                this.rendered(MessageKey.TYPE_MUTE));
        this.run(this.console, "unmute #" + mute.id() + " -r sorry");

        final Punishment ended = this.service.byId(mute.id()).join().orElseThrow();
        Assertions.assertThat(ended.end().orElseThrow().kind()).isEqualTo(EndKind.REVOKED);
        Assertions.assertThat(ended.end().orElseThrow().reason()).contains("sorry");
    }

    @Test
    void theOwnPermissionOnlyLiftsOwnPunishments() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.BAN), Permissions.revokeOwn(PunishmentType.BAN));
        this.run(this.console, "ban Steve -r by console");

        this.run(mod, "unban Steve");
        this.saidLast(mod, MessageKey.REVOKE_FAILURE_NOT_OWN);
        Assertions.assertThat(this.active(PunishmentType.BAN)).isOne();

        this.run(this.console, "unban Steve");
        this.run(mod, "ban Steve -r by mod");
        this.run(mod, "unban Steve");
        Assertions.assertThat(this.active(PunishmentType.BAN)).isZero();
    }

    private Punishment newest() {
        return this.service.query(PunishmentQuery.builder().build()).join().items().getFirst();
    }

    @Test
    void theVoidFlagVoidsInsteadOfRevoking() {
        this.run(this.console, "ban Steve -r one");
        final Punishment ban = this.newest();

        this.run(this.console, "unban Steve --void -r wrong person");

        Assertions.assertThat(this.active(PunishmentType.BAN)).isZero();
        final Punishment voided = this.service.byId(ban.id()).join().orElseThrow();
        Assertions.assertThat(voided.end().orElseThrow().kind()).isEqualTo(EndKind.VOIDED);
        Assertions.assertThat(voided.voiding().orElseThrow().reason()).contains("wrong person");
        this.saidLast(this.console, MessageKey.VOID_DONE);

        this.run(this.console, "unban #" + ban.id() + " --void");
        this.saidLast(this.console, MessageKey.EDIT_FAILURE_ALREADY_VOIDED);
    }

    @Test
    void theVoidFlagNeedsTheVoidPermission() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.revoke(PunishmentType.MUTE));
        this.run(this.console, "mute Steve -r spam");

        this.run(mod, "unmute Steve --void");

        this.saidLast(mod, MessageKey.ERROR_NO_PERMISSION);
        Assertions.assertThat(this.active(PunishmentType.MUTE)).isOne();
        Assertions.assertThat(this.newest().voiding()).isEmpty();
    }

    @Test
    void theOwnPermissionOnlyVoidsOwnPunishments() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.punish(PunishmentType.WARN), Permissions.revokeOwn(PunishmentType.WARN),
                Permissions.voidPunishment(PunishmentType.WARN));
        this.run(this.console, "warn Steve -r by console");

        this.run(mod, "unwarn Steve --void");
        this.saidLast(mod, MessageKey.REVOKE_FAILURE_NOT_OWN);
        Assertions.assertThat(this.newest().voiding()).isEmpty();

        this.run(mod, "warn Steve -r by mod");
        this.run(mod, "unwarn Steve --void");
        Assertions.assertThat(this.active(PunishmentType.WARN)).isOne();
        Assertions.assertThat(this.service.query(PunishmentQuery.builder().build()).join()
                        .items())
                .allSatisfy(warn -> Assertions.assertThat(warn.voiding().isPresent())
                        .isEqualTo(warn.reason().equals("by mod")));
    }

    @Test
    void anEndedPunishmentCanBeVoidedById() {
        this.run(this.console, "ban Steve -r one");
        final Punishment ban = this.newest();
        this.run(this.console, "unban Steve");

        this.run(this.console, "unban #" + ban.id() + " --void -r mistake");

        final Punishment voided = this.service.byId(ban.id()).join().orElseThrow();
        Assertions.assertThat(voided.voiding().orElseThrow().reason()).contains("mistake");
        this.saidLast(this.console, MessageKey.VOID_DONE);
    }

    @Test
    void nothingToLiftIsSaid() {
        this.run(this.console, "unmute Steve");

        this.saidLast(this.console, MessageKey.REVOKE_FAILURE_NOT_FOUND);
    }
}
