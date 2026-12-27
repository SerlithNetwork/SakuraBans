package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;

class CheckAndAltCommandsTest extends CommandTest {

    private InetAddress other;

    @BeforeEach
    void players() {
        this.other = InetAddresses.parseLiteral("198.51.100.1").orElseThrow();
        this.known(STEVE, "Steve");
        this.known(ALEX, "Alex");
        this.players.recordConnection(STEVE, "Steve2", this.now.get().plusSeconds(60),
                this.other, "survival").join();
    }

    @Test
    void checkShowsWhatReachesThePlayer() {
        this.run(this.console, "checkban Steve2");
        this.saidLast(this.console, MessageKey.CHECK_NONE, "name", "Steve2");

        this.run(this.console, "ban 198.51.100.1 -r shared network");
        this.console.clear();
        this.run(this.console, "checkban Steve2");

        Assertions.assertThat(this.console.texts().getFirst())
                .matches(this.saying(MessageKey.CHECK_HEADER, "total", 1));
        Assertions.assertThat(this.console.texts().get(1)).contains("shared network");
    }

    @Test
    void checkByIdShowsAnyPunishment() {
        this.platform.join(STEVE, "Steve2", this.home);
        this.run(this.console, "kick Steve2 -r bye");
        final Punishment kick = this.service.query(PunishmentQuery.builder().build()).join()
                .items().getFirst();
        this.console.clear();

        this.run(this.console, "checkwarn #" + kick.id());

        this.said(this.console, MessageKey.CHECK_DETAIL, "type",
                this.rendered(MessageKey.TYPE_KICK), "reason", "bye");
    }

    @Test
    void altsAreAccountsSharingAnAddress() {
        this.run(this.console, "alts Alex");

        Assertions.assertThat(this.console.texts().getFirst()).matches(this.saying(
                MessageKey.ALTS_HEADER, "name", "Alex", "count", 1, "strictness", "normal",
                "page", 1, "pages", 1));
        Assertions.assertThat(this.console.texts().get(1)).contains("Steve2");
    }

    @Test
    void addressAndNameHistories() {
        this.run(this.console, "iphistory Steve2");
        Assertions.assertThat(this.console.texts()).hasSize(3)
                .anyMatch(this.saying(MessageKey.IPHISTORY_ENTRY, "address", "198.51.100.1",
                        "server", "survival"));

        this.console.clear();
        this.run(this.console, "namehistory Steve2");
        Assertions.assertThat(this.console.texts()).hasSize(3)
                .anyMatch(this.saying(MessageKey.NAMEHISTORY_ENTRY, "name", "Steve"));
    }

    @Test
    void lastUuidOfName() {
        this.run(this.console, "lastuuid steve2");
        Assertions.assertThat(this.console.last()).contains(STEVE.toString());

        this.run(this.console, "lastuuid Nobody");
        this.saidLast(this.console, MessageKey.LASTUUID_NONE, "name", "Nobody");
    }
}
