package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

/** With alts.iphistory-console-only off: the permission decides, addresses are censored. */
class IpHistoryForStaffTest extends CommandTest {

    @Override
    protected String configYaml() {
        return "alts:\n  iphistory-console-only: false\n";
    }

    @Test
    void staffWithThePermissionSeeCensoredAddresses() {
        this.known(STEVE, "Steve");
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod",
                Permissions.ALTS_IPHISTORY);

        this.run(mod, "iphistory Steve");

        final String all = String.join("\n", mod.texts());
        Assertions.assertThat(all).contains("203.0.*.*").doesNotContain("203.0.113.7");
        mod.clear();
        mod.grant(Permissions.VIEW_IPS);
        this.run(mod, "iphistory Steve");
        Assertions.assertThat(String.join("\n", mod.texts())).contains("203.0.113.7");
    }
}
