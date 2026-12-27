package net.serlith.sakurabans.core.bootstrap;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.serlith.sakurabans.api.SakuraBans;
import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.SakuraBansCore;
import net.serlith.sakurabans.core.TestConfig;
import net.serlith.sakurabans.core.enforce.LoginDecision;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.fake.FakePlatform;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.message.MessageTexts;
import net.serlith.sakurabans.core.model.LoginAttempt;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.ContainerDatabase;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.EnumSource;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Attempt notices travel between two instances on one database. */
@ParameterizedClass
@EnumSource(ContainerDatabase.class)
class StaffNoticesIT {

    private static final UUID STEVE = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");
    private static final Actor ADMIN = Actor.of(ConsoleOperator.INSTANCE, "console");
    /** Long enough for several polls of the other instance (every 250 ms here). */
    private static final long QUIET_PERIOD_MS = 1_500;

    @Parameter
    private ContainerDatabase container;

    @TempDir
    private Path first;

    @TempDir
    private Path second;

    private final RecordingLogger log = new RecordingLogger();
    private final FakePlatform lobby = new FakePlatform();
    private final FakePlatform survival = new FakePlatform();
    private CoreComponents alpha;
    private SakuraBansCore coreA;
    private SakuraBansCore coreB;
    private FakeOnlinePlayer staffA;
    private FakeOnlinePlayer staffB;
    private InetAddress home;
    private MessageTexts texts;

    private CoreComponents components(final Path dir, final String server) throws Exception {
        TestConfig.write(dir, "server:\n  name: " + server + "\n");
        return new CoreComponents(new CoreEnvironment(dir, this.log.logger(), false),
                InstantSource.system());
    }

    @BeforeEach
    void start() throws Exception {
        final String storage = this.container.freshStorageYaml().orElseThrow()
                + "sync:\n  mode: SQL\n  poll-interval: 250ms\n";
        Files.writeString(this.first.resolve("storage.yml"), storage);
        Files.writeString(this.second.resolve("storage.yml"), storage);
        this.alpha = this.components(this.first, "lobby");
        this.coreA = CoreBootstrap.create(this.alpha);
        this.texts = new MessageTexts(this.alpha.messages());
        this.coreB = CoreBootstrap.create(this.components(this.second, "survival"));
        this.coreA.start(this.lobby);
        // The API holder takes one instance per JVM; a real network has one per server.
        SakuraBans.unregister(SakuraBans.api());
        this.coreB.start(this.survival);
        this.home = InetAddress.getByName("203.0.113.7");
        final InetAddress staffAddress = InetAddress.getByName("198.51.100.9");
        this.staffA = this.lobby.join(UUID.randomUUID(), "Mod", staffAddress)
                .grant(Permissions.NOTIFY_ATTEMPT_JOIN);
        this.staffB = this.survival.join(UUID.randomUUID(), "ModFar", staffAddress)
                .grant(Permissions.NOTIFY_ATTEMPT_JOIN);
    }

    @AfterEach
    void stop() {
        this.coreA.stop();
        this.coreB.stop();
    }

    private static void eventually(final BooleanSupplier condition) {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!condition.getAsBoolean()) {
            Assertions.assertThat(System.nanoTime()).as("within 15 s").isLessThan(deadline);
            pause(25);
        }
    }

    private static void pause(final long millis) {
        try {
            Thread.sleep(millis);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private List<String> attempts(final List<Component> messages) {
        return messages.stream()
                .map(PlainTextComponentSerializer.plainText()::serialize)
                .filter(this.texts.of(MessageKey.NOTIFY_ATTEMPT_JOIN))
                .toList();
    }

    private Punishment ban(final boolean enforce) {
        return ((PunishResult.Success) this.alpha.punishmentService().punish(
                DraftPunishment.builder(PunishmentType.BAN, PlayerVictim.of(STEVE), ADMIN)
                        .reason("xray").build(),
                PunishOptions.builder().enforce(enforce).build()).join()).punishment();
    }

    private LoginDecision login(final SakuraBansCore core) {
        return core.loginGate().check(new LoginAttempt(STEVE, "Steve", this.home, null)).join();
    }

    @Test
    void attemptsOnOneInstanceAreSeenByStaffOnTheOtherOnce() {
        // Stored without enforcement: no instance holds Steve's join notices.
        this.ban(false);

        Assertions.assertThat(this.login(this.coreA)).isInstanceOf(LoginDecision.Denied.class);
        eventually(() -> !this.attempts(this.staffB.messages()).isEmpty());
        // Throttled on the instance it happened on: neither told nor sent again.
        Assertions.assertThat(this.login(this.coreA)).isInstanceOf(LoginDecision.Denied.class);
        pause(QUIET_PERIOD_MS);

        Assertions.assertThat(this.attempts(this.staffA.messages())).singleElement()
                .matches(this.texts.of(MessageKey.NOTIFY_ATTEMPT_JOIN, "name", "Steve"));
        Assertions.assertThat(this.attempts(this.staffB.messages())).singleElement()
                .isEqualTo(this.attempts(this.staffA.messages()).getFirst());
        Assertions.assertThat(this.attempts(this.lobby.consoleMessages())).hasSize(1);
        Assertions.assertThat(this.attempts(this.survival.consoleMessages())).hasSize(1);
    }

    @Test
    void theProxysFallbackAfterABanIsNotAnnounced() {
        final FakeOnlinePlayer steve = this.survival.join(STEVE, "Steve", this.home);

        // Banned on lobby while on survival: survival disconnects them, and the proxy sends
        // them to lobby, which refuses them.
        this.ban(true);
        eventually(() -> steve.disconnectReason().isPresent());
        this.survival.leave(STEVE);
        Assertions.assertThat(this.login(this.coreA)).isInstanceOf(LoginDecision.Denied.class);
        Assertions.assertThat(this.login(this.coreB)).isInstanceOf(LoginDecision.Denied.class);
        pause(QUIET_PERIOD_MS);

        Assertions.assertThat(this.attempts(this.staffA.messages())).isEmpty();
        Assertions.assertThat(this.attempts(this.staffB.messages())).isEmpty();
        Assertions.assertThat(this.attempts(this.lobby.consoleMessages())).isEmpty();
        Assertions.assertThat(this.attempts(this.survival.consoleMessages())).isEmpty();
    }
}
