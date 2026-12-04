package net.serlith.sakurabans.core.bootstrap;

import net.kyori.adventure.text.Component;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.SakuraBansCore;
import net.serlith.sakurabans.core.concurrent.LifecycleState;
import net.serlith.sakurabans.core.configuration.ReloadResult;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.fake.FakePlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.InstantSource;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CoreBootstrapTest {

    @TempDir
    private Path dir;

    private final RecordingLogger log = new RecordingLogger();

    private CoreComponents components() {
        return new CoreComponents(
                new CoreEnvironment(this.dir, this.log.logger(), false),
                InstantSource.system());
    }

    @Test
    void constructingTheComponentsTouchesNothing() {
        final long threadsBefore = sakuraThreads();

        final CoreComponents components = this.components();

        assertThat(this.dir).isEmptyDirectory();
        assertThat(sakuraThreads()).isEqualTo(threadsBefore);
        assertThat(components.lifecycle().state()).isEqualTo(LifecycleState.NEW);
        assertThatThrownBy(() -> components.platform().onlinePlayers())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void phaseOneReadsTheFilesAndPhaseTwoBindsThePlatform() {
        final CoreComponents components = this.components();

        final SakuraBansCore core = CoreBootstrap.create(components);

        assertThat(core.state()).isEqualTo(LifecycleState.CREATED);
        assertThat(this.dir.resolve("config.yml")).isRegularFile();
        assertThat(this.dir.resolve("lang/en_US.yml")).isRegularFile();
        assertThat(components.platform().bound()).isFalse();

        final FakePlatform platform = new FakePlatform();
        core.start(platform);

        assertThat(core.state()).isEqualTo(LifecycleState.RUNNING);
        final UUID uuid = UUID.randomUUID();
        platform.join(uuid, "Sakura", InetAddress.getLoopbackAddress());
        assertThat(components.platform().player(uuid)).isPresent();
        assertThatThrownBy(() -> core.start(platform)).isInstanceOf(IllegalStateException.class);

        core.stop();
    }

    @Test
    void theEnvironmentTheCoreIsGivenReachesTheConfiguration() throws Exception {
        final CoreComponents components = new CoreComponents(new CoreEnvironment(this.dir,
                this.log.logger(), false, Map.of("SAKURABANS_SERVER_NAME", "from-env",
                        "SAKURABANS_STORAGE_ADDRESS_HASH_KEY",
                        "bootstrap-environment-key-0123456789")), InstantSource.system());

        final SakuraBansCore core = CoreBootstrap.create(components);

        assertThat(components.config().settings().server().name()).isEqualTo("from-env");
        assertThat(components.config().storage().addressHashKey())
                .isEqualTo("bootstrap-environment-key-0123456789");
        assertThat(Files.readString(this.dir.resolve("storage.yml")))
                .doesNotContain("bootstrap-environment-key");
        assertThat(core.state()).isEqualTo(LifecycleState.CREATED);
    }

    @Test
    void badVariablesRefusePhaseOne() {
        final CoreEnvironment environment = new CoreEnvironment(this.dir, this.log.logger(),
                false, Map.of("SAKURABANS_REASONS_DEFAULT", "x"));

        assertThatThrownBy(() -> CoreBootstrap.create(new CoreComponents(environment,
                InstantSource.system()))).isInstanceOf(IllegalStateException.class);
        assertThat(this.log.entries("error")).isNotEmpty();
    }

    @Test
    void anInvalidConfigYmlIsSetAsideAndTheCoreStartsOnTheDefaults() throws Exception {
        final String broken = "server:\n  name: lobby\nenforcement:\n"
                + "  address-strictness: NOPE\n";
        Files.writeString(this.dir.resolve("config.yml"), broken);
        final CoreComponents components = this.components();

        final SakuraBansCore core = CoreBootstrap.create(components);

        assertThat(core.state()).isEqualTo(LifecycleState.CREATED);
        assertThat(components.config().settings().server().name()).isNull();
        try (Stream<Path> files = Files.list(this.dir)) {
            assertThat(files.filter(file -> file.getFileName().toString()
                    .startsWith("config.yml.broken-"))).singleElement()
                    .satisfies(aside -> assertThat(aside).hasContent(broken));
        }
        assertThat(this.errors())
                .anyMatch(line -> line.contains("enforcement.address-strictness"))
                .anyMatch(line -> line.contains("config.yml.broken-"))
                .anyMatch(line -> line.contains("DEFAULT settings"));
        core.start(new FakePlatform());
        assertThat(core.state()).isEqualTo(LifecycleState.RUNNING);
        core.stop();
    }

    @Test
    void anInvalidOtherFileRefusesPhaseOneAndIsReportedNotThrown() throws Exception {
        Files.writeString(this.dir.resolve("limits.yml"),
                "reduce-to-limit: true\nconsole-cooldown: soon\ngroups: {}\n");

        assertThatThrownBy(() -> CoreBootstrap.create(this.components()))
                .isInstanceOf(IllegalStateException.class);

        final RecordingLogger reported = new RecordingLogger();
        assertThat(CoreBootstrap.createOrReport(
                new CoreEnvironment(this.dir, reported.logger(), false))).isEmpty();
        final List<RecordingLogger.Entry> errors = reported.entries("error");
        assertThat(errors).extracting(RecordingLogger.Entry::format)
                .anyMatch(line -> line.contains("limits.yml: console-cooldown"))
                .last().asString().isEqualTo(SakuraBansCore.NOT_RUNNING);
        assertThat(errors).as("the key path is the message; no stack trace")
                .noneMatch(entry -> Arrays.stream(entry.arguments())
                        .anyMatch(argument -> argument instanceof Throwable));
        assertThat(this.dir.resolve("limits.yml")).content().contains("console-cooldown: soon");
    }

    @Test
    void failedStartsAreReportedOnceAndLeaveTheCoreStopped() throws Exception {
        // Another address-hash-key than the one the database was set up with.
        final SakuraBansCore first = CoreBootstrap.create(this.components());
        first.start(new FakePlatform());
        first.stop();
        final Path storage = this.dir.resolve("storage.yml");
        Files.writeString(storage, Files.readString(storage).replaceAll(
                "(?m)^address-hash-key:.*$",
                "address-hash-key: 'another-address-hash-key-0123456789-abcdef'"));
        final RecordingLogger reported = new RecordingLogger();
        final CoreComponents components = new CoreComponents(
                new CoreEnvironment(this.dir, reported.logger(), false), InstantSource.system());
        final SakuraBansCore core = CoreBootstrap.create(components);

        assertThat(core.startOrReport(new FakePlatform())).isFalse();

        assertThat(core.state()).isEqualTo(LifecycleState.STOPPED);
        assertThat(components.lifecycle().startFailed()).isTrue();
        assertThat(components.executors().terminated()).isTrue();
        final List<RecordingLogger.Entry> errors = reported.entries("error");
        assertThat(errors).extracting(RecordingLogger.Entry::format)
                .anyMatch(line -> line.startsWith("SakuraBans failed to start: storage.yml:"
                        + " address-hash-key is not the key this database was set up with"))
                .last().asString().isEqualTo(SakuraBansCore.NOT_RUNNING);
        assertThat(errors.stream().filter(entry -> Arrays.stream(entry.arguments())
                .anyMatch(argument -> argument instanceof Throwable)))
                .as("the stack trace, once").hasSize(1);
        assertThatThrownBy(core::reload).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void startsThatWorkAreNotReported() {
        final CoreComponents components = this.components();
        final SakuraBansCore core = CoreBootstrap.create(components);

        assertThat(core.startOrReport(new FakePlatform())).isTrue();

        assertThat(core.state()).isEqualTo(LifecycleState.RUNNING);
        assertThat(components.lifecycle().startFailed()).isFalse();
        assertThat(this.log.entries("error")).isEmpty();
        core.stop();
    }

    private List<String> errors() {
        return this.log.entries("error").stream().map(RecordingLogger.Entry::format).toList();
    }

    @Test
    void reloadOnlyWhileRunning() {
        final SakuraBansCore core = CoreBootstrap.create(this.components());

        assertThatThrownBy(core::reload).isInstanceOf(IllegalStateException.class);
        core.start(new FakePlatform());
        assertThat(core.reload()).isInstanceOf(ReloadResult.Reloaded.class);
        core.stop();
        assertThatThrownBy(core::reload).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void stopLeavesNoThreadsBehind() throws Exception {
        final long threadsBefore = sakuraThreads();
        final CoreComponents components = this.components();
        final SakuraBansCore core = CoreBootstrap.create(components);
        core.start(new FakePlatform());
        final CountDownLatch ran = new CountDownLatch(2);
        components.executors().repeat(Duration.ZERO, Duration.ofMillis(10), ran::countDown);
        components.executors().worker().execute(ran::countDown);
        assertThat(ran.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(sakuraThreads()).as("the timer thread").isGreaterThan(threadsBefore);

        core.stop();

        assertThat(core.state()).isEqualTo(LifecycleState.STOPPED);
        assertThat(components.executors().terminated()).isTrue();
        assertThat(sakuraThreads()).isEqualTo(threadsBefore);
        core.stop();
        assertThat(this.log.entries("info").stream().map(RecordingLogger.Entry::format)
                .filter(line -> line.contains("disabled"))).hasSize(1);
    }

    @Test
    void stopBeforeStartIsClean() {
        final CoreComponents components = this.components();
        final SakuraBansCore core = CoreBootstrap.create(components);

        core.stop();

        assertThat(core.state()).isEqualTo(LifecycleState.STOPPED);
        assertThat(components.executors().terminated()).isTrue();
        assertThatThrownBy(() -> core.start(new FakePlatform()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void playerHopsAreDroppedOnceThePlayerLeft() {
        final FakePlatform platform = new FakePlatform();
        final UUID uuid = UUID.randomUUID();
        final FakeOnlinePlayer player =
                platform.join(uuid, "Sakura", InetAddress.getLoopbackAddress());

        player.disconnect(Component.text("bye"));
        player.disconnect(Component.text("again"));

        assertThat(player.disconnectReason()).contains(Component.text("bye"));
        assertThat(platform.player(uuid)).isEmpty();
    }

    /** Platform threads only; virtual worker threads are checked through {@code terminated()}. */
    private static long sakuraThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.getName().startsWith("sakurabans-") && thread.isAlive())
                .count();
    }
}
