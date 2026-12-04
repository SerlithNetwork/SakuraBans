package net.serlith.sakurabans.core.storage.repository;

import net.serlith.sakurabans.core.storage.DatabaseTest;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.dbo.records.SbAddressesRecord;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/** {@link AddressRepository#upsert}: the one writer of {@code sb_addresses}. */
class AddressRepositoryTest extends DatabaseTest {

    private byte[] upsert(final InetAddress address, final Instant at) {
        return this.storage.writeRetryingConflicts(configuration -> AddressRepository.upsert(
                configuration.dsl(), this.hasher, address, at)).join();
    }

    private SbAddressesRecord row(final InetAddress address) {
        return this.read(dsl -> dsl.selectFrom(SakuraTables.ADDRESSES)
                .where(SakuraTables.ADDRESSES.HASH.eq(this.hasher.hash(address)))
                .fetchSingle());
    }

    @Test
    void newAddressIsStoredUnderItsHash() throws Exception {
        final InetAddress address = InetAddress.getByName("203.0.113.7");

        Assertions.assertThat(this.upsert(address, this.now.get()))
                .isEqualTo(this.hasher.hash(address));

        final SbAddressesRecord row = this.row(address);
        Assertions.assertThat(row.address()).isEqualTo(address);
        Assertions.assertThat(row.firstSeen()).isEqualTo(this.now.get());
    }

    @Test
    void ipv4MappedAddressIsStoredAsIpv4() throws Exception {
        final InetAddress mapped = InetAddress.getByName("::ffff:203.0.113.8");

        this.upsert(mapped, this.now.get());

        Assertions.assertThat(this.row(InetAddress.getByName("203.0.113.8")).address())
                .isEqualTo(InetAddress.getByName("203.0.113.8"));
    }

    @Test
    void existingAddressKeepsItsRow() throws Exception {
        final InetAddress address = InetAddress.getByName("2001:db8::7");
        final Instant first = this.now.get();
        this.upsert(address, first);

        this.upsert(address, first.plus(Duration.ofDays(1)));

        Assertions.assertThat(this.count(SakuraTables.ADDRESSES)).isOne();
        Assertions.assertThat(this.row(address).firstSeen()).isEqualTo(first);
    }

    @Test
    void redactedAddressGetsItsAddressBackWhenSeenAgain() throws Exception {
        final InetAddress address = InetAddress.getByName("198.51.100.9");
        final Instant first = this.now.get();
        this.upsert(address, first);
        this.read(dsl -> dsl.update(SakuraTables.ADDRESSES)
                .setNull(SakuraTables.ADDRESSES.ADDRESS).execute());
        Assertions.assertThat(this.row(address).address()).isNull();

        this.upsert(address, first.plus(Duration.ofDays(1)));

        Assertions.assertThat(this.row(address).address()).isEqualTo(address);
        Assertions.assertThat(this.row(address).firstSeen()).isEqualTo(first);
    }

    @Test
    void concurrentInsertsOfOneNewAddressStoreOneRow() throws Exception {
        final List<InetAddress> addresses = List.of(InetAddress.getByName("198.51.100.40"),
                InetAddress.getByName("198.51.100.41"));

        final List<CompletableFuture<byte[]>> racing = IntStream.range(0, 32)
                .mapToObj(i -> this.storage.writeRetryingConflicts(configuration ->
                        AddressRepository.upsert(configuration.dsl(), this.hasher,
                                addresses.get(i % 2), this.now.get())))
                .toList();
        racing.forEach(CompletableFuture::join);

        Assertions.assertThat(this.count(SakuraTables.ADDRESSES)).isEqualTo(2);
    }
}
