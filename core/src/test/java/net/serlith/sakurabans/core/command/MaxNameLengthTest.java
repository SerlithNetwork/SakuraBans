package net.serlith.sakurabans.core.command;

import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/** {@code players.max-name-length}: how long a name commands take as a player. */
class MaxNameLengthTest extends CommandTest {

    private static final UUID LONG = UUID.fromString("5d1c2b3a-4e5f-4a6b-8c7d-9e0f1a2b3c4d");

    @Override
    protected String configYaml() {
        return "players:\n  max-name-length: 20\n";
    }

    private long bans() {
        return this.service.count(PunishmentQuery.builder().types(PunishmentType.BAN).build())
                .join();
    }

    @Test
    void namesUpToTheLengthArePlayers() {
        final String name = "x".repeat(20);
        this.known(LONG, name);

        this.run(this.console, "ban " + name + " -r griefing");

        Assertions.assertThat(this.bans()).isOne();
    }

    @Test
    void longerNamesAreNoTargets() {
        final String name = "x".repeat(21);
        this.known(LONG, name);

        this.run(this.console, "ban " + name + " -r griefing");

        Assertions.assertThat(this.bans()).isZero();
    }

    @Test
    void addloginTakesTheLength() {
        this.run(this.console, "sb addlogin " + "y".repeat(20) + " " + LONG + " 203.0.113.7");

        Assertions.assertThat(this.players.profile(LONG).join()).isPresent();
    }
}
