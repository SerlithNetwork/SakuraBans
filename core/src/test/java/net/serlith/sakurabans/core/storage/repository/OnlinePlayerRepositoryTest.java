package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.core.storage.DatabaseTest;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.util.InetAddresses;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

class OnlinePlayerRepositoryTest extends DatabaseTest {

    private static final String LOBBY = "00000000-0000-0000-0000-00000000000a";
    private static final String SURVIVAL = "00000000-0000-0000-0000-00000000000b";
    private static final String GONE = "00000000-0000-0000-0000-00000000000c";
    private static final UUID STEVE = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");
    private static final UUID ALEX = UUID.fromString("ec561538-f3fd-461d-aff5-086b22154bce");
    private static final Duration ALIVE = Duration.ofMinutes(3);

    private OnlinePlayerRepository online;
    private InstanceRepository instances;

    @BeforeEach
    void repositories() {
        this.online = new OnlinePlayerRepository(this.storage);
        this.instances = new InstanceRepository(this.storage);
        this.seen(LOBBY, this.now.get());
        this.seen(SURVIVAL, this.now.get());
    }

    private void seen(final String id, final Instant at) {
        this.instances.write(new InstanceRepository.Instance(id, "server", List.of(), "paper",
                "1", at, at, "{}"), Instant.EPOCH).join();
    }

    private boolean elsewhere(final UUID uuid, final String self) {
        return this.online.onlineElsewhere(uuid, self, this.now.get().minus(ALIVE)).join();
    }

    private int rows() {
        return this.count(SakuraTables.ONLINE_PLAYERS);
    }

    @Test
    void playersAreOnlineWhereTheyAreListedUntilRemoved() {
        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).isFalse();

        this.online.add(STEVE, SURVIVAL, this.now.get()).join();
        // Listed again (a join the quit of which was lost): still one row.
        this.online.add(STEVE, SURVIVAL, this.now.get().plusSeconds(5)).join();

        Assertions.assertThat(this.rows()).isOne();
        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).isTrue();
        Assertions.assertThat(this.elsewhere(STEVE, SURVIVAL)).as("its own rows don't count")
                .isFalse();
        Assertions.assertThat(this.elsewhere(ALEX, LOBBY)).isFalse();

        this.online.remove(STEVE, SURVIVAL).join();
        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).isFalse();
        Assertions.assertThat(this.rows()).isZero();
    }

    @Test
    void playersSwitchingServersAreOnBothMeanwhile() {
        this.online.add(STEVE, LOBBY, this.now.get()).join();
        this.online.add(STEVE, SURVIVAL, this.now.get()).join();
        Assertions.assertThat(this.rows()).isEqualTo(2);

        this.online.remove(STEVE, LOBBY).join();
        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).isTrue();
    }

    @Test
    void rowsOfServersThatMissedTheirHeartbeatsAreIgnored() {
        this.online.add(STEVE, SURVIVAL, this.now.get()).join();

        this.now.set(this.now.get().plus(ALIVE));
        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).as("seen exactly that long ago")
                .isTrue();
        this.now.set(this.now.get().plusMillis(1));
        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).isFalse();
        Assertions.assertThat(this.rows()).as("ignored, not removed").isOne();

        // Its next heartbeat makes them count again.
        this.seen(SURVIVAL, this.now.get());
        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).isTrue();
    }

    @Test
    void serversTheRegistryDoesNotKnowHaveNobody() {
        this.online.add(STEVE, GONE, this.now.get()).join();

        Assertions.assertThat(this.elsewhere(STEVE, LOBBY)).isFalse();
    }

    @Test
    void startingReplacesTheServersRowsAndDropsThoseOfForgottenServers() {
        this.online.add(STEVE, LOBBY, this.now.get()).join();
        this.online.add(ALEX, SURVIVAL, this.now.get()).join();
        this.online.add(ALEX, GONE, this.now.get()).join();

        this.online.replace(LOBBY, List.of(ALEX), this.now.get()).join();

        Assertions.assertThat(this.elsewhere(STEVE, SURVIVAL)).as("left by a crash").isFalse();
        Assertions.assertThat(this.elsewhere(ALEX, SURVIVAL)).as("online at the start").isTrue();
        Assertions.assertThat(this.elsewhere(ALEX, LOBBY)).as("another server's row is kept")
                .isTrue();
        Assertions.assertThat(this.count(SakuraTables.ONLINE_PLAYERS,
                SakuraTables.ONLINE_PLAYERS.INSTANCE_ID.eq(GONE))).isZero();

        this.online.clear(LOBBY).join();
        Assertions.assertThat(this.elsewhere(ALEX, SURVIVAL)).isFalse();
        Assertions.assertThat(this.rows()).isOne();
    }

    @Test
    void theAddressesOfTheOtherServersPlayersAreTheirLastRecordedOnes() {
        final InetAddress home = InetAddresses.parseLiteral("203.0.113.7").orElseThrow();
        final InetAddress office = InetAddresses.parseLiteral("2001:db8::9").orElseThrow();
        final PlayerRepository players = new PlayerRepository(this.storage, this.hasher);
        players.recordConnection(STEVE, "Steve", this.now.get(), home, null).join();
        players.recordConnection(ALEX, "Alex", this.now.get(), office, null).join();
        this.online.add(STEVE, SURVIVAL, this.now.get()).join();
        this.online.add(ALEX, LOBBY, this.now.get()).join();

        Assertions.assertThat(this.online.addressesElsewhere(LOBBY,
                this.now.get().minus(ALIVE)).join()).containsExactly(home);
        Assertions.assertThat(this.online.addressesElsewhere(SURVIVAL,
                this.now.get().minus(ALIVE)).join()).containsExactly(office);

        this.now.set(this.now.get().plus(ALIVE).plusMillis(1));
        Assertions.assertThat(this.online.addressesElsewhere(LOBBY,
                this.now.get().minus(ALIVE)).join()).as("a dead server's players").isEmpty();
    }
}
