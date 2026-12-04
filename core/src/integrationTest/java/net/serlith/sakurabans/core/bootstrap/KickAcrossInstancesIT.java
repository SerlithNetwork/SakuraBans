package net.serlith.sakurabans.core.bootstrap;

import net.serlith.sakurabans.api.SakuraBans;
import net.serlith.sakurabans.api.model.Actor;
import net.serlith.sakurabans.api.model.ConsoleOperator;
import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.RecordingLogger;
import net.serlith.sakurabans.core.SakuraBansCore;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.fake.FakePlatform;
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
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * A kick needs its victim online somewhere: two instances on one database, each listing its
 * own players for the other.
 */
@ParameterizedClass
@EnumSource(ContainerDatabase.class)
class KickAcrossInstancesIT {

    private static final UUID STEVE = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");
    private static final PlayerVictim VICTIM = PlayerVictim.of(STEVE);
    private static final Actor ADMIN = Actor.of(ConsoleOperator.INSTANCE, "console");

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
    private CoreComponents beta;
    private SakuraBansCore coreA;
    private SakuraBansCore coreB;
    private InetAddress home;

    private CoreComponents components(final Path dir, final String server) throws Exception {
        Files.writeString(dir.resolve("config.yml"), "server:\n  name: " + server + "\n");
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
        this.beta = this.components(this.second, "survival");
        this.coreA = CoreBootstrap.create(this.alpha);
        this.coreB = CoreBootstrap.create(this.beta);
        this.coreA.start(this.lobby);
        // The API holder takes one instance per JVM; a real network has one per server.
        SakuraBans.unregister(SakuraBans.api());
        this.coreB.start(this.survival);
        this.home = InetAddress.getByName("203.0.113.7");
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
            try {
                Thread.sleep(25);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    private PunishResult kickFromLobby() {
        return this.alpha.punishmentService().punish(DraftPunishment.builder(
                PunishmentType.KICK, VICTIM, ADMIN).reason("bye").build(),
                // The cooldown of limits.yml is checked first and isn't what this is about.
                PunishOptions.builder().bypassLimits(true).build()).join();
    }

    private boolean onlineForLobby() {
        return this.alpha.presence().online(VICTIM).join();
    }

    private long stored() {
        return this.alpha.punishmentService().query(PunishmentQuery.builder().build()).join()
                .total();
    }

    private FakeOnlinePlayer joinSurvival() {
        final FakeOnlinePlayer steve = this.survival.join(STEVE, "Steve", this.home);
        this.coreB.loginGate().joined(STEVE);
        eventually(this::onlineForLobby);
        return steve;
    }

    private static PunishResult.Failure.Reason reason(final PunishResult result) {
        Assertions.assertThat(result).isInstanceOf(PunishResult.Failure.class);
        return ((PunishResult.Failure) result).reason();
    }

    @Test
    void kicksFromOneServerNeedThePlayerOnOneOfThem() {
        Assertions.assertThat(reason(this.kickFromLobby()))
                .isEqualTo(PunishResult.Failure.Reason.NOT_ONLINE);
        Assertions.assertThat(this.stored()).isZero();

        final FakeOnlinePlayer steve = this.joinSurvival();
        Assertions.assertThat(this.kickFromLobby()).isInstanceOf(PunishResult.Success.class);
        eventually(() -> steve.disconnectReason().isPresent());

        // Their quit takes them off the list again.
        this.coreB.loginGate().quit(STEVE);
        eventually(() -> !this.onlineForLobby());
        Assertions.assertThat(reason(this.kickFromLobby()))
                .isEqualTo(PunishResult.Failure.Reason.NOT_ONLINE);
        Assertions.assertThat(this.stored()).isOne();
    }

    @Test
    void anUnrecordedKickReachesThePlayerOnTheOtherServer() {
        Assertions.assertThat(this.alpha.punishmentService().kickUnrecorded(ADMIN, STEVE, "bye")
                .join()).contains(PunishResult.Failure.Reason.NOT_ONLINE);

        final FakeOnlinePlayer steve = this.joinSurvival();
        Assertions.assertThat(this.alpha.punishmentService().kickUnrecorded(ADMIN, STEVE, "bye")
                .join()).isEmpty();
        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(this.stored()).isZero();
    }

    @Test
    void stoppingTakesTheServersPlayersOffTheList() {
        this.joinSurvival();

        this.coreB.stop();

        Assertions.assertThat(this.onlineForLobby()).isFalse();
        Assertions.assertThat(reason(this.kickFromLobby()))
                .isEqualTo(PunishResult.Failure.Reason.NOT_ONLINE);
    }

    @Test
    void startingListsWhoIsAlreadyOnTheServer() throws Exception {
        this.coreB.stop();
        // A proxy plugin is loaded with players online; so is a plugin after a failed start.
        this.survival.join(STEVE, "Steve", this.home);
        Assertions.assertThat(this.onlineForLobby()).isFalse();

        this.beta = this.components(this.second, "survival");
        this.coreB = CoreBootstrap.create(this.beta);
        this.coreB.start(this.survival);

        Assertions.assertThat(this.onlineForLobby()).isTrue();
        Assertions.assertThat(this.log.entries("error")).isEmpty();
    }
}
