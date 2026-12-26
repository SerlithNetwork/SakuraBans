package net.serlith.sakurabans.core.storage;

import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import net.serlith.sakurabans.core.storage.repository.MetaRepository;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletionException;

class StorageServiceTest extends DatabaseTest {

    @Test
    void runsQueriesOnWorkers() {
        if (this.onH2()) {
            Assertions.assertThat(this.dir.resolve("sakurabans.mv.db")).isRegularFile();
        }
        final String thread = this.storage.read(dsl -> Thread.currentThread().getName()).join();
        Assertions.assertThat(thread).startsWith("sakurabans-worker-");
        Assertions.assertThat(this.storage.read(dsl -> dsl.fetchCount(SakuraTables.SCOPES)).join())
                .isOne();
    }

    @Test
    void failedWritesRollBack() {
        Assertions.assertThatThrownBy(() -> this.storage.write(configuration -> {
            configuration.dsl().insertInto(SakuraTables.META)
                    .set(SakuraTables.META.K, "x").set(SakuraTables.META.V, "1").execute();
            throw new IllegalStateException("boom");
        }).join()).isInstanceOf(CompletionException.class);

        Assertions.assertThat(new MetaRepository(this.storage).get("x").join()).isEmpty();
    }

    @Test
    void stoppedStorageFailsFutures() {
        this.storage.stop();

        Assertions.assertThat(this.storage.running()).isFalse();
        Assertions.assertThatThrownBy(() -> this.storage.read(dsl -> 1).join())
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void metaValuesCanBeSetReplacedAndRemoved() {
        final MetaRepository meta = new MetaRepository(this.storage);

        meta.put("display_id_secret", "a").join();
        Assertions.assertThat(meta.putIfAbsent("display_id_secret", "b").join()).isFalse();
        meta.put("display_id_secret", "c").join();
        Assertions.assertThat(meta.get("display_id_secret").join()).contains("c");
        meta.remove("display_id_secret").join();
        Assertions.assertThat(meta.get("display_id_secret").join()).isEmpty();
    }

    @Test
    void oneInstanceHoldsLeasesUntilTheyExpireOrAreReleased() throws InterruptedException {
        final Lease first = new Lease(this.storage, UUID.randomUUID());
        final Lease second = new Lease(this.storage, UUID.randomUUID());
        final Duration ttl = Duration.ofSeconds(30);

        Assertions.assertThat(first.tryAcquire("sweeper", ttl).join()).isTrue();
        Assertions.assertThat(second.tryAcquire("sweeper", ttl).join()).isFalse();
        Assertions.assertThat(first.tryAcquire("sweeper", ttl).join()).as("renewal").isTrue();

        first.release("sweeper").join();
        Assertions.assertThat(second.tryAcquire("sweeper", Duration.ofMillis(1)).join()).isTrue();
        // Expiry is the database's time, so the test waits for it.
        Thread.sleep(50);
        Assertions.assertThat(first.tryAcquire("sweeper", ttl).join()).as("expired").isTrue();
        Assertions.assertThat(second.tryAcquire("sweeper", ttl).join()).isFalse();

        second.release("sweeper").join();
        Assertions.assertThat(second.tryAcquire("sweeper", ttl).join())
                .as("not second's to release").isFalse();
        first.release("sweeper").join();
        Assertions.assertThat(second.tryAcquire("sweeper", ttl).join()).isTrue();
    }

    @Test
    void hostClocksRunningAheadDoNotTakeAnotherServersLease() {
        final Lease first = new Lease(this.storage, UUID.randomUUID());
        final Lease second = new Lease(this.storage, UUID.randomUUID());
        final Duration ttl = Duration.ofSeconds(30);
        Assertions.assertThat(first.tryAcquire("sweeper", ttl).join()).isTrue();

        // The hosts' clocks (the tests' clock) are not what a lease goes by.
        this.now.set(this.now.get().plus(Duration.ofMinutes(10)));
        Assertions.assertThat(second.tryAcquire("sweeper", ttl).join()).isFalse();
        this.now.set(this.now.get().minus(Duration.ofMinutes(20)));
        Assertions.assertThat(first.tryAcquire("sweeper", ttl).join()).as("renewal").isTrue();
        Assertions.assertThat(second.tryAcquire("sweeper", ttl).join()).isFalse();
    }
}
