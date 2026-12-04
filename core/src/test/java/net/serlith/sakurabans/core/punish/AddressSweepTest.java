package net.serlith.sakurabans.core.punish;

import net.serlith.sakurabans.api.model.AddressVictim;
import net.serlith.sakurabans.api.model.CompositeVictim;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Victim;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.repository.AddressRepository;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/** The hourly sweep of sb_addresses rows nothing refers to (D46). */
class AddressSweepTest extends ServiceTest {

    private static InetAddress address(final String text) {
        try {
            return InetAddress.getByName(text);
        } catch (final UnknownHostException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private void connect(final UUID uuid, final InetAddress address) {
        this.players.recordConnection(uuid, "P" + uuid.toString().substring(0, 8),
                this.now.get(), address, "lobby").join();
    }

    private void unlink(final UUID uuid, final InetAddress address) {
        Assertions.assertThat(this.players.forget(uuid, address, MODERATOR, this.now.get())
                .join()).isOne();
    }

    private void punish(final Victim victim) {
        Assertions.assertThat(this.service.punish(DraftPunishment.builder(PunishmentType.BAN,
                victim, MODERATOR).build(), PunishOptions.defaults()).join())
                .isInstanceOf(PunishResult.Success.class);
    }

    private boolean stored(final InetAddress address) {
        return this.count(SakuraTables.ADDRESSES,
                SakuraTables.ADDRESSES.HASH.eq(this.hasher.hash(address))) == 1;
    }

    /** Past the grace period and the hourly interval. */
    private void sweepLater() {
        this.now.set(this.now.get().plus(AddressSweep.GRACE).plus(AddressSweep.INTERVAL));
        this.sweeper.sweep().join();
    }

    private List<String> infoLines() {
        return this.log.entries("info").stream().map(RecordingLogger.Entry::format).toList();
    }

    @Test
    void anUnlinkedAddressGoesOnceNothingRefersToIt() {
        final InetAddress unlinked = address("198.51.100.70");
        this.connect(STEVE, unlinked);
        this.unlink(STEVE, unlinked);
        Assertions.assertThat(this.stored(unlinked)).isTrue();

        this.sweepLater();

        Assertions.assertThat(this.stored(unlinked)).isFalse();
        Assertions.assertThat(this.infoLines()).filteredOn(line -> line.contains("addresses"))
                .singleElement().asString().contains("Deleted 1 addresses");
    }

    @Test
    void anAddressStaysWhileAnythingRefersToIt() {
        final UUID bob = UUID.randomUUID();
        // Another account's history.
        final InetAddress shared = address("198.51.100.71");
        this.connect(STEVE, shared);
        this.connect(ALEX, shared);
        this.unlink(STEVE, shared);
        // An address victim.
        final InetAddress victim = address("198.51.100.72");
        this.connect(bob, victim);
        this.punish(AddressVictim.of(victim));
        this.unlink(bob, victim);
        // A composite victim.
        final InetAddress composite = address("198.51.100.73");
        this.punish(CompositeVictim.of(bob, composite));
        // An allow-list entry.
        final InetAddress allowed = address("198.51.100.74");
        this.allowList.allow(allowed, MODERATOR, null).join();
        // The address a punished account had when it was punished.
        final InetAddress issued = address("198.51.100.75");
        final UUID carl = UUID.randomUUID();
        this.connect(carl, issued);
        this.punish(PlayerVictim.of(carl));
        this.unlink(carl, issued);
        // A last address without history (a history row unlinked by hand).
        final InetAddress last = address("198.51.100.76");
        final UUID dana = UUID.randomUUID();
        this.connect(dana, last);
        this.read(dsl -> dsl.deleteFrom(SakuraTables.PLAYER_ADDRESSES)
                .where(SakuraTables.PLAYER_ADDRESSES.UUID.eq(dana)).execute());
        // Nothing.
        final InetAddress orphan = address("198.51.100.77");
        this.connect(UUID.randomUUID(), orphan);
        this.read(dsl -> dsl.deleteFrom(SakuraTables.PLAYER_ADDRESSES)
                .where(SakuraTables.PLAYER_ADDRESSES.ADDRESS_HASH
                        .eq(this.hasher.hash(orphan))).execute());
        this.read(dsl -> dsl.update(SakuraTables.PLAYERS)
                .setNull(SakuraTables.PLAYERS.LAST_ADDRESS_HASH)
                .where(SakuraTables.PLAYERS.LAST_ADDRESS_HASH.eq(this.hasher.hash(orphan)))
                .execute());

        this.sweepLater();

        Assertions.assertThat(List.of(shared, victim, composite, allowed, issued, last))
                .allMatch(this::stored);
        Assertions.assertThat(this.stored(orphan)).isFalse();

        // Once the allow-list entry is gone, so is its address.
        this.allowList.disallow(allowed, MODERATOR).join();
        this.sweepLater();
        Assertions.assertThat(this.stored(allowed)).isFalse();
        Assertions.assertThat(this.stored(shared)).isTrue();
    }

    @Test
    void rowsWithinTheGracePeriodStay() {
        final InetAddress unlinked = address("198.51.100.78");
        this.connect(STEVE, unlinked);
        this.unlink(STEVE, unlinked);

        this.now.set(this.now.get().plus(AddressSweep.GRACE).minus(Duration.ofMinutes(1)));
        this.sweeper.sweep().join();
        Assertions.assertThat(this.stored(unlinked)).isTrue();

        // An hour later the next run is due and the row is old enough.
        this.now.set(this.now.get().plus(AddressSweep.INTERVAL));
        this.sweeper.sweep().join();
        Assertions.assertThat(this.stored(unlinked)).isFalse();
    }

    @Test
    void runsAtMostHourly() {
        final InetAddress first = address("198.51.100.79");
        this.connect(STEVE, first);
        this.unlink(STEVE, first);
        this.sweepLater();
        final InetAddress second = address("198.51.100.80");
        this.connect(STEVE, second);
        this.unlink(STEVE, second);
        this.now.set(this.now.get().plus(AddressSweep.GRACE));
        // Sweeping again within the hour of the last run does nothing; past it, it does.
        this.sweeper.sweep().join();
        Assertions.assertThat(this.stored(second)).isTrue();
        this.now.set(this.now.get().plus(AddressSweep.INTERVAL));
        this.sweeper.sweep().join();
        Assertions.assertThat(this.stored(second)).isFalse();
    }

    @Test
    void oneStatementDeletesAtMostOneBatchAndRunsGoOnUntilDone() {
        final int count = AddressSweep.BATCH + 20;
        final UUID uuid = UUID.randomUUID();
        for (int i = 0; i < count; i++) {
            this.connect(uuid, address("10.0." + (i / 250) + "." + (i % 250)));
        }
        this.read(dsl -> dsl.deleteFrom(SakuraTables.PLAYER_ADDRESSES).execute());
        this.read(dsl -> dsl.update(SakuraTables.PLAYERS)
                .setNull(SakuraTables.PLAYERS.LAST_ADDRESS_HASH).execute());
        final AddressRepository repository = new AddressRepository(this.storage);
        this.now.set(this.now.get().plus(AddressSweep.GRACE).plus(AddressSweep.INTERVAL));

        Assertions.assertThat(repository.sweep(this.now.get().minus(AddressSweep.GRACE),
                AddressSweep.BATCH).join()).isEqualTo(AddressSweep.BATCH);
        Assertions.assertThat(this.count(SakuraTables.ADDRESSES)).isEqualTo(20);

        this.sweeper.sweep().join();
        Assertions.assertThat(this.count(SakuraTables.ADDRESSES)).isZero();
        Assertions.assertThat(this.infoLines()).anyMatch(line -> line.contains("Deleted 20"));
    }

    @Test
    void sweepsDuringLoginsBreakNoLogin() {
        // Old rows nothing refers to, which logins pick up again while the sweep deletes them.
        final List<InetAddress> addresses = IntStream.range(0, 60)
                .mapToObj(i -> address("10.1.0." + i)).toList();
        final UUID seed = UUID.randomUUID();
        addresses.forEach(address -> this.connect(seed, address));
        this.read(dsl -> dsl.deleteFrom(SakuraTables.PLAYER_ADDRESSES).execute());
        this.read(dsl -> dsl.update(SakuraTables.PLAYERS)
                .setNull(SakuraTables.PLAYERS.LAST_ADDRESS_HASH).execute());
        this.now.set(this.now.get().plus(AddressSweep.GRACE).plus(AddressSweep.INTERVAL));
        final AddressRepository repository = new AddressRepository(this.storage);

        final List<CompletableFuture<?>> work = new ArrayList<>();
        final List<UUID> accounts = new ArrayList<>();
        for (int i = 0; i < addresses.size(); i++) {
            final UUID account = UUID.randomUUID();
            accounts.add(account);
            work.add(this.players.recordConnection(account, "L" + i, this.now.get(),
                    addresses.get(i), "lobby"));
            if (i % 10 == 0) {
                work.add(repository.sweep(this.now.get().minus(AddressSweep.GRACE), 7));
            }
        }
        work.forEach(CompletableFuture::join);

        // Every login recorded its link; at worst a row swept at that moment reads as
        // redacted until the address is seen again, which stores it again.
        for (int i = 0; i < addresses.size(); i++) {
            Assertions.assertThat(this.players.addresses(accounts.get(i)).join()).singleElement()
                    .satisfies(record -> Assertions.assertThat(record.hash()).isNotEmpty());
            this.connect(accounts.get(i), addresses.get(i));
            Assertions.assertThat(this.players.addresses(accounts.get(i)).join()).singleElement()
                    .satisfies(record -> Assertions.assertThat(record.redacted()).isFalse());
        }
    }
}
