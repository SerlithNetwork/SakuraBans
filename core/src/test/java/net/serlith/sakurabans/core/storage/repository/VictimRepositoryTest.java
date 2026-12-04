package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.core.storage.DatabaseTest;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

class VictimRepositoryTest extends DatabaseTest {

    private VictimRepository victims;
    private List<Victim> everyKind;

    @BeforeEach
    void create() throws Exception {
        this.victims = new VictimRepository(this.storage, this.hasher);
        final UUID uuid = UUID.randomUUID();
        this.everyKind = List.of(
                PlayerVictim.of(uuid),
                AddressVictim.of(InetAddress.getByName("203.0.113.7")),
                AddressVictim.of(InetAddress.getByName("2001:db8::7")),
                CompositeVictim.of(uuid, InetAddress.getByName("203.0.113.7")),
                AddressRangeVictim.of(InetAddress.getByName("203.0.113.0"), 24),
                AddressRangeVictim.of(InetAddress.getByName("203.0.113.0"), 16),
                AddressRangeVictim.of(InetAddress.getByName("2001:db8::"), 32));
    }

    @Test
    void everyKindOfVictimRoundTrips() {
        for (final Victim victim : this.everyKind) {
            final long id = this.victims.id(victim, this.now.get()).join();

            Assertions.assertThat(this.victims.byId(id).join()).as(victim.toString())
                    .contains(victim);
            Assertions.assertThat(this.victims.id(victim, this.now.get()).join())
                    .as("same row").isEqualTo(id);
        }
        Assertions.assertThat(this.count(SakuraTables.VICTIMS)).isEqualTo(this.everyKind.size());
        // The two single addresses are stored once each, the composite shares one of them;
        // a range keeps its network in its own row.
        Assertions.assertThat(this.count(SakuraTables.ADDRESSES)).isEqualTo(2);
        Assertions.assertThat(this.count(SakuraTables.VICTIMS,
                SakuraTables.VICTIMS.NETWORK.isNotNull())).isEqualTo(3);
    }

    @Test
    void redactedAddressReadsAsErasedVictimAndComesBackWhenNamedAgain() throws Exception {
        final InetAddress address = InetAddress.getByName("198.51.100.9");
        final UUID uuid = UUID.randomUUID();
        final long single = this.victims.id(AddressVictim.of(address), this.now.get()).join();
        final long composite = this.victims.id(CompositeVictim.of(uuid, address),
                this.now.get()).join();
        this.redact(address);

        final String hash = this.hasher.hex(address);
        Assertions.assertThat(this.victims.byId(single).join())
                .contains(ErasedAddressVictim.of(hash, null));
        Assertions.assertThat(this.victims.byId(composite).join())
                .contains(ErasedAddressVictim.of(hash, uuid));
        Assertions.assertThat(this.victims.find(ErasedAddressVictim.of(hash, uuid)).join())
                .as("found by its hash").contains(composite);

        Assertions.assertThat(this.victims.id(AddressVictim.of(address), this.now.get()).join())
                .isEqualTo(single);
        Assertions.assertThat(this.victims.byId(composite).join())
                .contains(CompositeVictim.of(uuid, address));
    }

    @Test
    void anErasedVictimIsNeverCreated() {
        Assertions.assertThatThrownBy(() -> this.victims.id(
                ErasedAddressVictim.of("ab".repeat(32), null), this.now.get()).join())
                .hasCauseInstanceOf(IllegalArgumentException.class);
        Assertions.assertThat(this.count(SakuraTables.VICTIMS)).isZero();
    }

    @Test
    void findingNeverCreates() {
        final Victim victim = this.everyKind.getFirst();

        Assertions.assertThat(this.victims.find(victim).join()).isEmpty();
        final long id = this.victims.id(victim, this.now.get()).join();
        Assertions.assertThat(this.victims.find(victim).join()).contains(id);
        Assertions.assertThat(this.victims.byId(id + 1000).join()).isEmpty();
    }

    @Test
    void racingCreationsShareOneRow() {
        final Victim victim = PlayerVictim.of(UUID.randomUUID());

        final List<CompletableFuture<Long>> racing = IntStream.range(0, 16)
                .mapToObj(ignored -> this.victims.id(victim, this.now.get())).toList();

        final Set<Long> ids = Set.copyOf(racing.stream().map(CompletableFuture::join).toList());
        Assertions.assertThat(ids).hasSize(1);
        Assertions.assertThat(this.count(SakuraTables.VICTIMS)).isOne();
    }

    @Test
    void racingAddressVictimsShareOneRowAndOneAddress() throws Exception {
        final Victim victim = AddressVictim.of(InetAddress.getByName("198.51.100.30"));

        final List<CompletableFuture<Long>> racing = IntStream.range(0, 16)
                .mapToObj(ignored -> this.victims.id(victim, this.now.get())).toList();

        final Set<Long> ids = Set.copyOf(racing.stream().map(CompletableFuture::join).toList());
        Assertions.assertThat(ids).hasSize(1);
        Assertions.assertThat(this.count(SakuraTables.ADDRESSES)).isOne();
    }

    private void redact(final InetAddress address) {
        this.read(dsl -> dsl.update(SakuraTables.ADDRESSES)
                .setNull(SakuraTables.ADDRESSES.ADDRESS)
                .where(SakuraTables.ADDRESSES.HASH.eq(this.hasher.hash(address)))
                .execute());
    }
}
