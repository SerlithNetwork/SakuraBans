package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

/** {@code enforcement.chain-unban}: every unban of a player is a chain unban. */
class ChainUnbanSettingTest extends CommandTest {

    @Override
    protected String configYaml() {
        return "enforcement:\n  chain-unban: true\n";
    }

    @Test
    void theSettingChainsEveryUnban() {
        this.known(STEVE, "Steve");
        this.run(this.console, "ban Steve -r one");
        this.run(this.console, "ban 203.0.113.7 -r two");

        this.run(this.console, "unban Steve");

        this.saidLast(this.console, MessageKey.REVOKE_BAN, "target", "Steve", "count", 2);
        Assertions.assertThat(this.service.count(PunishmentQuery.builder()
                .types(PunishmentType.BAN).activeOnly(true).build()).join()).isZero();
    }

}
