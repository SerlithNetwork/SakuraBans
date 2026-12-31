package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.core.admin.InstanceRegistry;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.repository.InstanceRepository;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code /alts <address>}: who used an address, and who of an alt list is online. */
class AltsByAddressTest extends CommandTest {

    private static final UUID BOB = UUID.fromString("2b1c9e5a-7f3d-4c8e-9a6b-1d2e3f4a5b6c");
    private static final String SURVIVAL = "5e1f0000-0000-4000-8000-000000000002";

    private InetAddress office;

    @BeforeEach
    void fixture() throws Exception {
        this.office = InetAddress.getByName("198.51.100.20");
        this.known(STEVE, "Steve");
        this.known(ALEX, "Alex");
        this.players.recordConnection(BOB, "Bob", this.now.get(), this.office, null).join();
    }

    private String line(final FakeCommandActor actor, final String name) {
        return actor.texts().stream().filter(text -> text.contains(name)).findFirst()
                .orElseThrow();
    }

    @Test
    void theAccountsRecordedOnAnAddressAreListed() {
        this.run(this.console, "alts 203.0.113.7");

        Assertions.assertThat(this.console.texts().getFirst()).matches(this.saying(
                MessageKey.ALTS_ADDRESS_HEADER, "address", "203.0.113.7", "count", 2,
                "page", 1, "pages", 1));
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("Steve", "Alex").doesNotContain("Bob");
    }

    @Test
    void anAddressNobodyUsedHasNone() {
        this.run(this.console, "alts 192.0.2.99");

        this.saidLast(this.console, MessageKey.ALTS_ADDRESS_NONE, "address", "192.0.2.99");
    }

    @Test
    void allowedAddressesAndAccountsLinkNobody() {
        this.allowList.allow(ALEX, MODERATOR, null).join();
        this.run(this.console, "alts 203.0.113.7");
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("Steve").doesNotContain("Alex");

        this.console.clear();
        this.allowList.allow(this.home, MODERATOR, null).join();
        this.run(this.console, "alts 203.0.113.7");
        this.saidLast(this.console, MessageKey.ALTS_ADDRESS_NONE, "address", "203.0.113.7");
    }

    @Test
    void staffWithoutViewIpsNeverReadTheAddressBack() {
        final FakeCommandActor mod = FakeCommandActor.player(MOD, "Mod", Permissions.ALTS_CHECK);
        this.run(mod, "alts 203.0.113.7");

        Assertions.assertThat(String.join("\n", mod.texts()))
                .contains("Steve", "Alex").doesNotContain("203.0.113.7");
    }

    @Test
    void rangesAreRefused() {
        this.run(this.console, "alts 203.0.113.0/24");

        this.saidLast(this.console, MessageKey.COMMAND_PLAYER_REQUIRED);
    }

    @Test
    void onlineAccountsAreMarkedHereAndOnOtherServers() {
        final String mark = this.rendered(MessageKey.ALTS_ONLINE);
        this.players.recordConnection(BOB, "Bob", this.now.get(), this.home, null).join();
        this.platform.join(STEVE, "Steve", this.home);
        final Instant now = this.now.get();
        new InstanceRepository(this.storage).write(new InstanceRepository.Instance(SURVIVAL,
                "survival", List.of(), "paper", "1", now, now, "{}"), Instant.EPOCH).join();
        this.onlinePlayers.add(ALEX, SURVIVAL, now).join();

        this.run(this.console, "alts 203.0.113.7");
        Assertions.assertThat(this.line(this.console, "Steve")).contains(mark);
        Assertions.assertThat(this.line(this.console, "Alex")).contains(mark);
        Assertions.assertThat(this.line(this.console, "Bob")).doesNotContain(mark);

        this.console.clear();
        this.run(this.console, "alts Bob");
        Assertions.assertThat(this.line(this.console, "Steve")).contains(mark);
        Assertions.assertThat(this.line(this.console, "Alex")).contains(mark);

        // A server that missed its heartbeats no longer has anybody.
        this.now.set(now.plus(InstanceRegistry.ALIVE).plusSeconds(1));
        this.console.clear();
        this.run(this.console, "alts 203.0.113.7");
        Assertions.assertThat(this.line(this.console, "Alex")).doesNotContain(mark);
    }

}
