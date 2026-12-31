package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code commands.console-only}: the listed commands refuse players, whatever they may do. */
class ConsoleOnlyCommandsTest extends CommandTest {

    private FakeCommandActor mod;

    @Override
    protected String configYaml() {
        return "commands:\n  labels:\n    alts: [dupeip, alts]\n"
                + "  console-only: [ban, ALTS, sakurabans]\n";
    }

    @BeforeEach
    void fixture() {
        this.known(STEVE, "Steve");
        this.mod = FakeCommandActor.player(MOD, "Mod", staffPermissions()).grant(
                Permissions.ALTS_CHECK, Permissions.ALTS_IPHISTORY, Permissions.ADMIN_STATUS);
    }

    private long bans() {
        return this.service.count(PunishmentQuery.builder().types(PunishmentType.BAN).build())
                .join();
    }

    @Test
    void listedCommandsRefusePlayers() {
        this.run(this.mod, "ban Steve -r griefing");

        this.saidLast(this.mod, MessageKey.RESET_CONSOLE_ONLY);
        Assertions.assertThat(this.bans()).isZero();
    }

    @Test
    void theConsoleStillRunsThem() {
        this.run(this.console, "ban Steve -r griefing");

        Assertions.assertThat(this.bans()).isOne();
    }

    @Test
    void otherCommandsAreUntouched() {
        this.run(this.mod, "mute Steve -r spam");

        this.neverSaid(this.mod, MessageKey.RESET_CONSOLE_ONLY);
        Assertions.assertThat(this.service.count(PunishmentQuery.builder()
                .types(PunishmentType.MUTE).build()).join()).isOne();
    }

    @Test
    void theNameCoversEveryLabelOfTheCommand() {
        this.run(this.mod, "dupeip Steve");
        this.saidLast(this.mod, MessageKey.RESET_CONSOLE_ONLY);

        this.mod.clear();
        this.run(this.mod, "alts Steve");
        this.saidLast(this.mod, MessageKey.RESET_CONSOLE_ONLY);
    }

    @Test
    void theRootCoversItsSubcommands() {
        this.run(this.mod, "sb status");

        this.saidLast(this.mod, MessageKey.RESET_CONSOLE_ONLY);
    }

    @Test
    void iphistoryIsNoLongerListedHere() {
        this.run(this.mod, "iphistory Steve");

        this.neverSaid(this.mod, MessageKey.RESET_CONSOLE_ONLY);
    }

}
