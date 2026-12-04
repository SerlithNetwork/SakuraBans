package net.serlith.sakurabans.core.permission;

import net.serlith.sakurabans.core.RecordingLogger;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

class LuckPermsBridgeTest {

    private static final UUID ID = UUID.randomUUID();

    private final RecordingLogger log = new RecordingLogger();

    private static final class Installed implements OfflinePermissions {

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public CompletableFuture<Optional<Boolean>> has(final UUID uuid, final String node) {
            return CompletableFuture.completedFuture(Optional.of(true));
        }

        @Override
        public CompletableFuture<OptionalInt> weight(final UUID uuid) {
            return CompletableFuture.completedFuture(OptionalInt.of(50));
        }
    }

    @Test
    void becomesAvailableOnceTheApiAppearsAfterConstruction() {
        final boolean[] loaded = {false};
        final LuckPermsBridge bridge = new LuckPermsBridge(() -> {
            if (!loaded[0]) {
                throw new ClassNotFoundException("net.luckperms.api.LuckPermsProvider");
            }
            return new Installed();
        }, this.log.logger());

        Assertions.assertThat(bridge.available()).isFalse();
        Assertions.assertThat(bridge.has(ID, "a.b").join()).isEmpty();

        loaded[0] = true;

        Assertions.assertThat(bridge.available()).isTrue();
        Assertions.assertThat(bridge.has(ID, "a.b").join()).contains(true);
        Assertions.assertThat(bridge.weight(ID).join()).hasValue(50);
    }

    @Test
    void foundApiIsNotLookedUpAgain() {
        final AtomicInteger lookups = new AtomicInteger();
        final LuckPermsBridge bridge = new LuckPermsBridge(() -> {
            lookups.incrementAndGet();
            return new Installed();
        }, this.log.logger());

        bridge.available();
        bridge.available();
        bridge.weight(ID);

        Assertions.assertThat(lookups).hasValue(1);
    }

    @Test
    void missingApiIsFinalOnlyAfterStart() {
        final AtomicInteger lookups = new AtomicInteger();
        final LuckPermsBridge bridge = new LuckPermsBridge(() -> {
            lookups.incrementAndGet();
            throw new ClassNotFoundException("net.luckperms.api.LuckPermsProvider");
        }, this.log.logger());

        bridge.available();
        bridge.available();
        Assertions.assertThat(lookups).hasValue(2);

        bridge.started();
        final int afterStart = lookups.get();
        bridge.available();
        bridge.available();

        Assertions.assertThat(lookups).hasValue(afterStart);
        Assertions.assertThat(this.log.entries("info")).hasSize(1);
        Assertions.assertThat(this.log.entries("info").getFirst().format())
                .contains("LuckPerms not found");
        Assertions.assertThat(this.log.entries("warn")).isEmpty();
    }

    @Test
    void apiThatIsNotEnabledYetIsRetriedAndWarnedOnce() {
        final boolean[] enabled = {false};
        final LuckPermsBridge bridge = new LuckPermsBridge(() -> {
            if (!enabled[0]) {
                throw new IllegalStateException("not loaded");
            }
            return new Installed();
        }, this.log.logger());

        bridge.started();
        Assertions.assertThat(bridge.available()).isFalse();
        Assertions.assertThat(bridge.available()).isFalse();
        enabled[0] = true;

        Assertions.assertThat(bridge.available()).isTrue();
        Assertions.assertThat(this.log.entries("warn")).hasSize(1);
    }

    @Test
    void startLogsThatLuckPermsIsHooked() {
        final LuckPermsBridge bridge = new LuckPermsBridge(Installed::new, this.log.logger());

        bridge.started();

        Assertions.assertThat(this.log.entries("info")).singleElement()
                .satisfies(entry -> Assertions.assertThat(entry.format())
                        .contains("LuckPerms found"));
    }
}
