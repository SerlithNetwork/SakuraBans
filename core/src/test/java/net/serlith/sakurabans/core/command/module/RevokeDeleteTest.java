package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.ConfirmationTracker;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code --delete} on the revoke commands, and {@code sakurabans.<type>.delete.own}. */
class RevokeDeleteTest extends CommandTest {

    @BeforeEach
    void steve() {
        this.known(STEVE, "Steve");
    }

    private long recorded(final PunishmentType type) {
        return this.service.count(PunishmentQuery.builder().types(type).build()).join();
    }

    private FakeCommandActor mod(final String... nodes) {
        return FakeCommandActor.player(MOD, "Mod", Permissions.punish(PunishmentType.BAN),
                Permissions.revoke(PunishmentType.BAN)).grant(nodes);
    }

    @Test
    void theFlagDeletesWhatTheCommandWouldLiftOnceConfirmed() {
        this.run(this.console, "ban Steve -r one");
        this.run(this.console, "mute Steve -r stays");

        this.run(this.console, "unban Steve --delete");
        this.saidLast(this.console, MessageKey.REVOKE_DELETE_CONFIRM, "target", "Steve",
                "count", 1);
        Assertions.assertThat(this.recorded(PunishmentType.BAN)).isOne();

        this.run(this.console, "unban Steve --delete --confirm");
        this.saidLast(this.console, MessageKey.REVOKE_DELETE_DONE, "target", "Steve", "count", 1);
        Assertions.assertThat(this.recorded(PunishmentType.BAN)).isZero();
        Assertions.assertThat(this.recorded(PunishmentType.MUTE)).isOne();
    }

    @Test
    void confirmingAloneOrTooLateAsksAgain() {
        this.run(this.console, "ban Steve -r one");

        this.run(this.console, "unban Steve --delete --confirm");
        this.saidLast(this.console, MessageKey.REVOKE_DELETE_CONFIRM, "target", "Steve",
                "count", 1);

        this.now.set(this.now.get().plus(ConfirmationTracker.WINDOW).plusSeconds(1));
        this.run(this.console, "unban Steve --delete --confirm");
        this.saidLast(this.console, MessageKey.REVOKE_DELETE_CONFIRM, "target", "Steve",
                "count", 1);
        Assertions.assertThat(this.recorded(PunishmentType.BAN)).isOne();
    }

    @Test
    void unwarnDeletesTheNewestWarningOnly() {
        this.run(this.console, "warn Steve -r one");
        this.run(this.console, "warn Steve -r two");

        this.run(this.console, "unwarn Steve --delete");
        this.run(this.console, "unwarn Steve --delete --confirm");

        Assertions.assertThat(this.service.query(PunishmentQuery.builder()
                        .types(PunishmentType.WARN).build()).join().items())
                .singleElement()
                .satisfies(left -> Assertions.assertThat(left.reason()).isEqualTo("one"));
    }

    @Test
    void deleteAndVoidExcludeEachOther() {
        this.run(this.console, "ban Steve -r one");

        this.run(this.console, "unban Steve --delete --void");

        this.saidLast(this.console, MessageKey.REVOKE_FAILURE_DELETE_CONFLICT);
    }

    @Test
    void theFlagNeedsDeletePermission() {
        this.run(this.console, "ban Steve -r one");
        final FakeCommandActor mod = this.mod();

        this.run(mod, "unban Steve --delete");

        Assertions.assertThat(mod.texts())
                .noneMatch(this.saying(MessageKey.REVOKE_DELETE_CONFIRM, "target", "Steve",
                        "count", 1));
        Assertions.assertThat(this.recorded(PunishmentType.BAN)).isOne();
    }

    @Test
    void theOwnNodeDeletesOnlyOwnPunishments() {
        final FakeCommandActor mod = this.mod(Permissions.deleteOwn(PunishmentType.BAN));
        // Online, so the service checks these nodes too, not only the command.
        this.platform.join(MOD, "Mod", this.home).grant(Permissions.punish(PunishmentType.BAN),
                Permissions.revoke(PunishmentType.BAN),
                Permissions.deleteOwn(PunishmentType.BAN));
        this.run(this.console, "ban Steve -r by console");

        this.run(mod, "unban Steve --delete");
        this.saidLast(mod, MessageKey.REVOKE_FAILURE_NOT_OWN);
        this.run(mod, "sb delete " + this.newest() + " --confirm");
        this.run(mod, "sb delete " + this.newest() + " --confirm");
        Assertions.assertThat(this.recorded(PunishmentType.BAN)).as("the console's").isOne();

        this.run(this.console, "unban Steve");
        this.run(mod, "ban Steve -r by mod");
        this.run(mod, "unban Steve --delete");
        this.run(mod, "unban Steve --delete --confirm");
        this.saidLast(mod, MessageKey.REVOKE_DELETE_DONE, "target", "Steve", "count", 1);
        Assertions.assertThat(this.recorded(PunishmentType.BAN)).isOne();

        this.run(mod, "ban Steve -r again");
        final long own = this.newest();
        this.run(mod, "sb delete " + own + " --confirm");
        this.run(mod, "sb delete " + own + " --confirm");
        Assertions.assertThat(this.service.byId(own).join()).isEmpty();
    }

    private long newest() {
        return this.service.query(PunishmentQuery.builder().build()).join().items().getFirst()
                .id();
    }

}
