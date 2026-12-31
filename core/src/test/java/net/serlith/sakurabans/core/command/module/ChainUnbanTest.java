package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.UUID;

/** {@code --chain} and {@code enforcement.chain-unban}: a player's address punishments go too. */
class ChainUnbanTest extends CommandTest {

    private static final UUID BOB = UUID.fromString("2b1c9e5a-7f3d-4c8e-9a6b-1d2e3f4a5b6c");

    private InetAddress office;

    @BeforeEach
    void fixture() {
        this.office = InetAddress.ofLiteral("198.51.100.20");
        this.known(STEVE, "Steve");
        this.players.recordConnection(STEVE, "Steve", this.now.get(), this.office, null).join();
        this.players.recordConnection(BOB, "Bob", this.now.get(),
                InetAddress.ofLiteral("192.0.2.9"), null).join();
    }

    private long active(final PunishmentType type) {
        return this.service.count(PunishmentQuery.builder().types(type).activeOnly(true).build())
                .join();
    }

    @Test
    void withoutTheFlagAddressBansStay() {
        this.run(this.console, "ban Steve -r one");
        this.run(this.console, "ban 198.51.100.20 -r two");

        this.run(this.console, "unban Steve");

        Assertions.assertThat(this.active(PunishmentType.BAN)).isOne();
        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "Steve", "count", 1);
    }

    @Test
    void theFlagLiftsTheBansOnEveryRecordedAddress() {
        this.run(this.console, "ban Steve -r one");
        this.run(this.console, "ban 203.0.113.7 -r two");
        this.run(this.console, "ban 198.51.100.20 -r three");
        this.run(this.console, "ban 192.0.2.9 -r another address");
        this.run(this.console, "mute 198.51.100.20 -r a mute stays");

        this.run(this.console, "unban Steve --chain");

        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "Steve", "count", 3);
        Assertions.assertThat(this.active(PunishmentType.BAN)).as("the address Steve never used")
                .isOne();
        Assertions.assertThat(this.active(PunishmentType.MUTE)).isOne();
    }

    @Test
    void addressBansAloneAreFound() {
        this.run(this.console, "ban 198.51.100.20 -r three");

        this.run(this.console, "unban Steve");
        this.saidLast(this.console, MessageKey.REVOKE_FAILURE_NOT_FOUND);

        this.run(this.console, "unban Steve --chain");
        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "Steve", "count", 1);
    }

    @Test
    void mutesChainToo() {
        this.run(this.console, "mute 198.51.100.20 -r spam");

        this.run(this.console, "unmute Steve --chain");

        Assertions.assertThat(this.active(PunishmentType.MUTE)).isZero();
    }

    @Test
    void theFlagNeedsItsPermissionAndKeepsTheOwnOnlyCheck() {
        this.run(this.console, "ban 198.51.100.20 -r three");
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.revokeOwn(PunishmentType.BAN));

        this.run(mod, "unban Steve --chain");
        Assertions.assertThat(this.active(PunishmentType.BAN)).as("no flag permission").isOne();

        mod.grant(Permissions.flag(PunishmentType.BAN, "chain"));
        this.run(mod, "unban Steve --chain");
        this.saidLast(mod, MessageKey.REVOKE_FAILURE_NOT_OWN);
        Assertions.assertThat(this.active(PunishmentType.BAN)).isOne();
    }

    @Test
    void warningsHaveNoChain() {
        this.run(this.console, "warn Steve -r one");

        this.run(this.console, "unwarn Steve --chain");

        Assertions.assertThat(this.active(PunishmentType.WARN)).isOne();
    }

}
