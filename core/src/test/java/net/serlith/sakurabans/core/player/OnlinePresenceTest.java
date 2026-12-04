package net.serlith.sakurabans.core.player;

import net.serlith.sakurabans.api.model.AddressRangeVictim;
import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.CompositeVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.admin.InstanceRegistry;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.repository.InstanceRepository;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

class OnlinePresenceTest extends ServiceTest {

    private static final String SURVIVAL = "5e1f0000-0000-4000-8000-000000000002";
    private static final InetAddress ELSEWHERE =
            InetAddresses.parseLiteral("198.51.100.44").orElseThrow();

    private void survivalSeen(final Instant at) {
        new InstanceRepository(this.storage).write(new InstanceRepository.Instance(SURVIVAL,
                "survival", List.of(), "paper", "1", at, at, "{}"), Instant.EPOCH).join();
    }

    private int rows(final String instance) {
        return this.count(SakuraTables.ONLINE_PLAYERS,
                SakuraTables.ONLINE_PLAYERS.INSTANCE_ID.eq(instance));
    }

    private boolean listedHere(final UUID uuid) {
        return this.count(SakuraTables.ONLINE_PLAYERS,
                SakuraTables.ONLINE_PLAYERS.INSTANCE_ID.eq(INSTANCE)
                        .and(SakuraTables.ONLINE_PLAYERS.UUID.eq(uuid))) == 1;
    }

    @Test
    void serversListTheirPlayersFromStartToStop() {
        // Left by a crash of this server, and by a player who is online as it starts.
        this.onlinePlayers.add(ALEX, INSTANCE, this.now.get()).join();
        this.onlinePlayers.add(STEVE, SURVIVAL, this.now.get()).join();
        this.survivalSeen(this.now.get());

        this.presence.start().join();

        Assertions.assertThat(this.listedHere(ALEX)).isFalse();
        Assertions.assertThat(this.listedHere(MOD)).as("online at the start").isTrue();
        Assertions.assertThat(this.rows(SURVIVAL)).as("another server's row").isOne();

        this.platform.join(STEVE, "Steve", this.home);
        this.loginGate.joined(STEVE);
        eventually(() -> this.listedHere(STEVE));

        this.platform.leave(STEVE);
        this.loginGate.quit(STEVE);
        eventually(() -> !this.listedHere(STEVE));

        this.presence.stop().join();
        Assertions.assertThat(this.rows(INSTANCE)).isZero();
        Assertions.assertThat(this.rows(SURVIVAL)).isOne();
        // Stopped: nothing is written anymore.
        this.loginGate.joined(STEVE);
        this.presence.stop().join();
        Assertions.assertThat(this.rows(INSTANCE)).isZero();
    }

    @Test
    void quitsRightAfterJoinsAreWrittenAfterThem() {
        this.presence.start().join();

        for (int round = 0; round < 25; round++) {
            this.presence.joined(STEVE);
            this.presence.quit(STEVE);
        }

        this.presence.stop().join();
        Assertions.assertThat(this.rows(INSTANCE)).isZero();
        this.presence.start().join();
        for (int round = 0; round < 25; round++) {
            this.presence.quit(ALEX);
            this.presence.joined(ALEX);
        }
        // The writes run one after the other, so the last one is the last.
        this.presence.joined(ALEX).join();
        Assertions.assertThat(this.listedHere(ALEX)).isTrue();
    }

    @Test
    void nothingIsWrittenBeforeTheServerHasItsRegistryIdOrBeforeTheStart() {
        final AtomicReference<String> id = new AtomicReference<>();
        final OnlinePresence unregistered = new OnlinePresence(this.platform,
                this.onlinePlayers, () -> Optional.ofNullable(id.get()), InstanceRegistry.ALIVE,
                this.clock, this.log.logger());

        unregistered.start().join();
        unregistered.joined(STEVE).join();
        unregistered.stop().join();
        this.presence.joined(STEVE).join();

        Assertions.assertThat(this.count(SakuraTables.ONLINE_PLAYERS)).isZero();
        Assertions.assertThat(this.log.entries("error")).isEmpty();
    }

    @Test
    void failedWritesAreLoggedAndTheNextOnesStillRun() {
        this.presence.start().join();
        // A registry id longer than the column.
        final AtomicReference<String> id = new AtomicReference<>("x".repeat(64));
        final OnlinePresence broken = new OnlinePresence(this.platform, this.onlinePlayers,
                () -> Optional.of(id.get()), InstanceRegistry.ALIVE, this.clock,
                this.log.logger());
        broken.start().join();
        Assertions.assertThat(this.log.entries("error")).isNotEmpty();

        id.set(SURVIVAL);
        broken.joined(STEVE).join();
        Assertions.assertThat(this.rows(SURVIVAL)).isOne();
    }

    @Test
    void playersAreOnlineHereOrOnAnotherLiveServer() {
        final PlayerVictim steve = PlayerVictim.of(STEVE);
        Assertions.assertThat(this.presence.online(steve).join()).isFalse();
        Assertions.assertThat(this.presence.online(PlayerVictim.of(MOD)).join()).isTrue();

        this.survivalSeen(this.now.get());
        this.onlinePlayers.add(STEVE, SURVIVAL, this.now.get()).join();
        Assertions.assertThat(this.presence.online(steve).join()).isTrue();

        this.now.set(this.now.get().plus(InstanceRegistry.ALIVE).plusSeconds(1));
        Assertions.assertThat(this.presence.online(steve).join())
                .as("survival missed three heartbeats").isFalse();
        this.platform.join(STEVE, "Steve", this.home);
        Assertions.assertThat(this.presence.online(steve).join()).isTrue();
    }

    @Test
    void thisServersOwnRowsAreNeverAsked() {
        // A row this server left behind says nothing: its own players are the platform's.
        this.onlinePlayers.add(STEVE, INSTANCE, this.now.get()).join();
        new InstanceRepository(this.storage).write(new InstanceRepository.Instance(INSTANCE,
                "lobby", List.of(), "paper", "1", this.now.get(), this.now.get(), "{}"),
                Instant.EPOCH).join();

        Assertions.assertThat(this.presence.online(PlayerVictim.of(STEVE)).join()).isFalse();
    }

    @Test
    void addressesAndRangesAreOnlineWhenSomebodyWithThemIs() {
        final AddressVictim home = AddressVictim.of(this.home);
        final AddressRangeVictim net = AddressRangeVictim.of(this.home, 24);
        final AddressVictim away = AddressVictim.of(ELSEWHERE);
        final AddressRangeVictim awayNet = AddressRangeVictim.of(ELSEWHERE, 24);
        // The moderator is online in home's /24, at another address.
        Assertions.assertThat(this.presence.online(home).join()).isFalse();
        Assertions.assertThat(this.presence.online(net).join()).isTrue();
        Assertions.assertThat(this.presence.online(away).join()).isFalse();
        Assertions.assertThat(this.presence.online(awayNet).join()).isFalse();
        Assertions.assertThat(this.presence.online(CompositeVictim.of(STEVE, ELSEWHERE)).join())
                .isFalse();
        Assertions.assertThat(this.presence.online(CompositeVictim.of(MOD, ELSEWHERE)).join())
                .as("the account is online").isTrue();

        // On another server, by the address their login recorded.
        this.survivalSeen(this.now.get());
        this.players.recordConnection(STEVE, "Steve", this.now.get(), ELSEWHERE, null).join();
        this.onlinePlayers.add(STEVE, SURVIVAL, this.now.get()).join();
        Assertions.assertThat(this.presence.online(away).join()).isTrue();
        Assertions.assertThat(this.presence.online(awayNet).join()).isTrue();
        Assertions.assertThat(this.presence.online(CompositeVictim.of(ALEX, ELSEWHERE)).join())
                .as("the address is online").isTrue();
        Assertions.assertThat(this.presence.online(home).join()).isFalse();

        this.platform.join(ALEX, "Alex", this.home);
        Assertions.assertThat(this.presence.online(home).join()).isTrue();
    }
}
