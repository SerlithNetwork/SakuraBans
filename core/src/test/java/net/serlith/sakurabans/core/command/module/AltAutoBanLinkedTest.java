package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.model.Scope;
import net.serlith.sakurabans.api.model.ServerScope;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.enforce.AltAutoBans;
import net.serlith.sakurabans.core.enforce.LoginDecision;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.model.LoginAttempt;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * {@code alts.auto-ban: ON_JOIN_LINKED}.
 *
 * <pre>
 * STEVE  home (joins)      ALEX  home (banned on "lobby")      BOB   home
 * CARL   home (exempt)     DAVE  home (hidden)                 FRAN  another address
 * </pre>
 */
class AltAutoBanLinkedTest extends CommandTest {

    private static final UUID BOB = UUID.fromString("2b1c9e5a-7f3d-4c8e-9a6b-1d2e3f4a5b6c");
    private static final UUID CARL = UUID.fromString("3c2d0f6b-8a4e-4d9f-ab7c-2e3f4a5b6c7d");
    private static final UUID DAVE = UUID.fromString("4d3e1a7c-9b5f-4e0a-bc8d-3f4a5b6c7d8e");
    private static final UUID FRAN = UUID.fromString("5e4f2b8d-ac6a-4f1b-8d9e-4a5b6c7d8e9f");

    private InetAddress other;

    @Override
    protected String configYaml() {
        return "alts:\n  auto-ban: ON_JOIN_LINKED\n  hidden-players: [dave]\n"
                + "exemption:\n  players: [" + CARL + "]\n";
    }

    @BeforeEach
    void fixture() {
        this.other = InetAddress.ofLiteral("198.51.100.9");
        for (final var entry : List.of(List.of(STEVE, "Steve"), List.of(ALEX, "Alex"),
                List.of(BOB, "Bob"), List.of(CARL, "Carl"), List.of(DAVE, "Dave"))) {
            this.known((UUID) entry.get(0), (String) entry.get(1));
            this.names.put((UUID) entry.get(0), (String) entry.get(1));
        }
        this.players.recordConnection(FRAN, "Fran", this.now.get(), this.other, null).join();
    }

    /** Banned while ON_BAN isn't listening, so only the join copies it. */
    private Punishment banAlex() {
        return this.banAlex(ServerScope.of("lobby"));
    }

    private Punishment banAlex(final @Nullable Scope scope) {
        this.autoBans.stop();
        this.service.punish(DraftPunishment.builder(PunishmentType.BAN, PlayerVictim.of(ALEX),
                        MODERATOR).reason("griefing").scope(scope)
                .duration(Duration.ofDays(7)).build(), PunishOptions.defaults()).join();
        this.autoBans.start();
        return this.bansOf(ALEX).getFirst();
    }

    private List<Punishment> bansOf(final UUID uuid) {
        return this.service.query(PunishmentQuery.builder().types(PunishmentType.BAN)
                .victim(PlayerVictim.of(uuid)).activeOnly(true).build()).join().items();
    }

    private LoginDecision join(final UUID uuid, final String name, final InetAddress address) {
        return this.loginGate.check(new LoginAttempt(uuid, name, address, null)).join();
    }

    /** The step after an allowed login, waited for. */
    private void admitted(final UUID uuid, final String name, final InetAddress address) {
        this.autoBans.admitted(new LoginAttempt(uuid, name, address, null), List.of()).join();
    }

    @Test
    void joiningWithBannedAltBansTheJoinerAndTheOtherLinkedAccounts() {
        this.autoBans.accept().join();
        final Punishment first = this.banAlex();

        final LoginDecision decision = this.join(STEVE, "Steve", this.home);

        Assertions.assertThat(decision).as("decided before the alts are read")
                .isInstanceOf(LoginDecision.Allowed.class);
        eventually(() -> this.bansOf(STEVE).size() == 1 && this.bansOf(BOB).size() == 1);
        final Punishment copy = this.bansOf(STEVE).getFirst();
        Assertions.assertThat(copy.reason()).isEqualTo("griefing");
        Assertions.assertThat(copy.scope()).isEqualTo(ServerScope.of("lobby"));
        Assertions.assertThat(copy.source()).isEqualTo(AltAutoBans.SOURCE);
        Assertions.assertThat(copy.operator()).isEqualTo(first.operator());
        Assertions.assertThat(copy.expiresAt()).isEqualTo(first.expiresAt());
        Assertions.assertThat(this.bansOf(ALEX)).as("already banned").hasSize(1);
        Assertions.assertThat(this.bansOf(CARL)).as("exempt").isEmpty();
        Assertions.assertThat(this.bansOf(DAVE)).as("hidden").isEmpty();
    }

    @Test
    void anOnlineJoinerIsDisconnectedByTheNewBan() {
        this.autoBans.accept().join();
        this.banAlex(null);
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.join(STEVE, "Steve", this.home);

        eventually(() -> steve.disconnectReason().isPresent());
    }

    @Test
    void nothingHappensWithoutBannedAlt() {
        this.autoBans.accept().join();

        this.admitted(STEVE, "Steve", this.home);
        this.admitted(FRAN, "Fran", this.other);

        Assertions.assertThat(this.bansOf(STEVE)).isEmpty();
        Assertions.assertThat(this.bansOf(BOB)).isEmpty();
    }

    @Test
    void nothingHappensUntilTheConsoleAccepts() {
        this.banAlex();

        this.admitted(STEVE, "Steve", this.home);

        Assertions.assertThat(this.bansOf(STEVE)).isEmpty();
    }

    @Test
    void hiddenAndAllowedJoinersAreLeftAlone() {
        this.autoBans.accept().join();
        this.banAlex();
        this.allowList.allow(BOB, MODERATOR, null).join();

        this.admitted(DAVE, "Dave", this.home);
        this.admitted(BOB, "Bob", this.home);

        Assertions.assertThat(this.bansOf(DAVE)).isEmpty();
        Assertions.assertThat(this.bansOf(BOB)).isEmpty();
        Assertions.assertThat(this.bansOf(STEVE)).as("nobody else was banned through them")
                .isEmpty();
    }

}
