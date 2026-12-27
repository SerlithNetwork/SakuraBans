package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.allow.AllowedAddress;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.sync.SyncPacket;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;

class AllowAndUnlinkCommandsTest extends CommandTest {

    @BeforeEach
    void steve() {
        this.known(STEVE, "Steve");
    }

    @Test
    void allowListedEntriesCanBeAddedListedAndRemoved() {
        this.run(this.console, "sakurabans allow list");
        this.saidLast(this.console, MessageKey.ALLOW_LIST_EMPTY);

        this.run(this.console, "sakurabans allow add Steve shares the school network");
        this.saidLast(this.console, MessageKey.ALLOW_ADDED, "target", "Steve");
        Assertions.assertThat(this.allowList.isAllowed(STEVE)).isTrue();
        this.run(this.console, "sakurabans allow add Steve");
        this.saidLast(this.console, MessageKey.ALLOW_ALREADY);
        this.run(this.console, "sakurabans allow add 198.51.100.4");

        this.run(this.console, "sakurabans allow list");
        this.said(this.console, MessageKey.ALLOW_LIST_ENTRY, "target", "Steve", "note",
                "shares the school network");
        Assertions.assertThat(this.console.texts())
                .anySatisfy(line -> Assertions.assertThat(line).contains("198.51.100.4"));

        this.run(this.console, "sakurabans allow remove Steve");
        Assertions.assertThat(this.allowList.isAllowed(STEVE)).isFalse();
        this.run(this.console, "sakurabans allow remove Steve");
        this.saidLast(this.console, MessageKey.ALLOW_NOT_LISTED);
    }

    @Test
    void checkSaysWhetherPlayerOrAddressIsListedAndWhoAddedIt() {
        this.run(this.console, "sakurabans allow check Steve");
        this.saidLast(this.console, MessageKey.ALLOW_NOT_LISTED, "target", "Steve");

        this.run(this.console, "sakurabans allow add Steve shares the school network");
        this.run(this.console, "sakurabans allow check Steve");
        this.saidLast(this.console, MessageKey.ALLOW_CHECK_LISTED, "target", "Steve",
                "operator", this.consoleName(), "note", "shares the school network");

        this.run(this.console, "sakurabans allow check 198.51.100.4");
        this.saidLast(this.console, MessageKey.ALLOW_NOT_LISTED);
        this.run(this.console, "sakurabans allow add 198.51.100.4");
        this.run(this.console, "sakurabans allow check 198.51.100.4");
        this.saidLast(this.console, MessageKey.ALLOW_CHECK_LISTED, "target", "198.51.100.4",
                "operator", this.consoleName(), "note", "-");

        this.run(this.console, "sakurabans allow remove Steve");
        this.run(this.console, "sakurabans allow check Steve");
        this.saidLast(this.console, MessageKey.ALLOW_NOT_LISTED);
    }

    @Test
    void unlinkForgetsOneOrEveryAddress() {
        this.players.recordConnection(STEVE, "Steve", this.now.get(), this.alsoHome(), null)
                .join();

        this.run(this.console, "sakurabans unlink Steve 203.0.113.7");
        this.saidLast(this.console, MessageKey.UNLINK_DONE, "count", 1, "name", "Steve");
        this.run(this.console, "sakurabans unlink Steve");
        this.saidLast(this.console, MessageKey.UNLINK_DONE, "count", 1, "name", "Steve");
        this.run(this.console, "sakurabans unlink Steve");
        this.saidLast(this.console, MessageKey.UNLINK_NONE);
        this.run(this.console, "sakurabans unlink Steve nonsense");
        this.saidLast(this.console, MessageKey.UNLINK_NOT_ADDRESS, "input", "nonsense");
        Assertions.assertThat(this.players.addresses(STEVE).join()).isEmpty();
    }

    private InetAddress alsoHome() {
        return InetAddresses.parseLiteral("198.51.100.9").orElseThrow();
    }
}
