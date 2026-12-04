package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.allow.AllowedAddress;
import net.serlith.sakurabans.core.command.CommandTest;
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
        Assertions.assertThat(this.console.last()).contains("allow list is empty");

        this.run(this.console, "sakurabans allow add Steve shares the school network");
        Assertions.assertThat(this.console.last()).contains("Allow-listed Steve");
        Assertions.assertThat(this.allowList.isAllowed(STEVE)).isTrue();
        this.run(this.console, "sakurabans allow add Steve");
        Assertions.assertThat(this.console.last()).contains("already allow-listed");
        this.run(this.console, "sakurabans allow add 198.51.100.4");

        this.run(this.console, "sakurabans allow list");
        Assertions.assertThat(this.console.texts()).anySatisfy(line ->
                Assertions.assertThat(line).contains("Steve", "shares the school network"));
        Assertions.assertThat(this.console.texts())
                .anySatisfy(line -> Assertions.assertThat(line).contains("198.51.100.4"));

        this.run(this.console, "sakurabans allow remove Steve");
        Assertions.assertThat(this.allowList.isAllowed(STEVE)).isFalse();
        this.run(this.console, "sakurabans allow remove Steve");
        Assertions.assertThat(this.console.last()).contains("isn't allow-listed");
    }

    @Test
    void checkSaysWhetherPlayerOrAddressIsListedAndWhoAddedIt() {
        this.run(this.console, "sakurabans allow check Steve");
        Assertions.assertThat(this.console.last()).contains("Steve isn't allow-listed");

        this.run(this.console, "sakurabans allow add Steve shares the school network");
        this.run(this.console, "sakurabans allow check Steve");
        Assertions.assertThat(this.console.last()).contains("Steve is allow-listed",
                "added by Console", "shares the school network");

        this.run(this.console, "sakurabans allow check 198.51.100.4");
        Assertions.assertThat(this.console.last()).contains("isn't allow-listed");
        this.run(this.console, "sakurabans allow add 198.51.100.4");
        this.run(this.console, "sakurabans allow check 198.51.100.4");
        Assertions.assertThat(this.console.last()).contains("198.51.100.4 is allow-listed",
                "added by Console", ": -)");

        this.run(this.console, "sakurabans allow remove Steve");
        this.run(this.console, "sakurabans allow check Steve");
        Assertions.assertThat(this.console.last()).contains("isn't allow-listed");
    }

    @Test
    void unlinkForgetsOneOrEveryAddress() {
        this.players.recordConnection(STEVE, "Steve", this.now.get(), this.alsoHome(), null)
                .join();

        this.run(this.console, "sakurabans unlink Steve 203.0.113.7");
        Assertions.assertThat(this.console.last()).contains("Forgot 1 address(es) of Steve");
        this.run(this.console, "sakurabans unlink Steve");
        Assertions.assertThat(this.console.last()).contains("Forgot 1 address(es) of Steve");
        this.run(this.console, "sakurabans unlink Steve");
        Assertions.assertThat(this.console.last()).contains("No such address");
        this.run(this.console, "sakurabans unlink Steve nonsense");
        Assertions.assertThat(this.console.last()).contains("is not an address");
        Assertions.assertThat(this.players.addresses(STEVE).join()).isEmpty();
    }

    private InetAddress alsoHome() {
        return InetAddresses.parseLiteral("198.51.100.9").orElseThrow();
    }

    @Test
    void anErasedAddressIsStillFoundAndReadsAgainOnceItIsSeen() {
        this.run(this.console, "sakurabans allow add 203.0.113.7");
        this.playerData.erase(STEVE, CONSOLE).join();
        this.run(this.console, "sakurabans allow list");
        Assertions.assertThat(this.console.last()).contains("erased address");

        this.run(this.console, "sakurabans allow check 203.0.113.7");
        Assertions.assertThat(this.console.last()).contains("is allow-listed");

        this.published.clear();
        this.loginGate.check(new LoginAttempt(ALEX, "Alex", this.home, null)).join();
        eventually(() -> this.allowList.entries().stream().anyMatch(entry ->
                entry instanceof AllowedAddress allowed && allowed.address().isPresent()));
        this.run(this.console, "sakurabans allow list");
        Assertions.assertThat(this.console.last()).contains("203.0.113.7")
                .doesNotContain("erased address");
        // The other servers read the list again too.
        Assertions.assertThat(this.published)
                .contains(new SyncPacket.AllowListChangedPacket());
    }
}
