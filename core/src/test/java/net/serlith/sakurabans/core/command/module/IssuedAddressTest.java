package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.*;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.api.punish.PunishResult;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.permission.Permissions;
import net.serlith.sakurabans.core.storage.dbo.SakuraTables;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.util.UUID;

/** The punishment-time address ({@code sb_punishments.issued_address_hash}) and /sb info. */
class IssuedAddressTest extends CommandTest {

    private static final UUID VIEWER = UUID.fromString("5b1c3d2e-0000-4000-8000-0000000000aa");

    @Override
    protected String configYaml() {
        return
                """
                display:
                  censor-ip-addresses: true
                """;
    }

    private Punishment punish(final Victim victim) {
        return ((PunishResult.Success) this.service.punish(DraftPunishment.builder(
                PunishmentType.BAN, victim, MODERATOR).duration(Duration.ofDays(1)).build(),
                PunishOptions.defaults()).join()).punishment();
    }

    private Punishment reload(final Punishment punishment) {
        return this.service.byId(punishment.id()).join().orElseThrow();
    }

    private void connect(final UUID uuid, final InetAddress address) {
        this.players.recordConnection(uuid, "Someone", this.now.get(), address, "lobby").join();
    }

    private static InetAddress ip(final String text) throws Exception {
        return InetAddress.getByName(text);
    }

    @Test
    void onlinePlayerIsPunishedWithTheAddressOfTheirConnection() throws Exception {
        this.connect(STEVE, this.home);
        final InetAddress current = ip("198.51.100.61");
        this.platform.join(STEVE, "Steve", current);

        final Punishment ban = this.punish(PlayerVictim.of(STEVE));

        Assertions.assertThat(ban.issuedAddress()).hasValueSatisfying(issued -> {
            Assertions.assertThat(issued.address()).contains(current);
            Assertions.assertThat(issued.hash()).isEqualTo(this.hasher.hex(current));
        });
        Assertions.assertThat(this.count(SakuraTables.ADDRESSES,
                SakuraTables.ADDRESSES.ADDRESS.eq(current))).as("stored on the way").isOne();
    }

    @Test
    void offlinePlayerIsPunishedWithTheLastRecordedAddress() throws Exception {
        this.connect(STEVE, ip("198.51.100.60"));
        this.connect(STEVE, this.home);

        Assertions.assertThat(this.punish(PlayerVictim.of(STEVE)).issuedAddress()
                .flatMap(KnownAddress::address)).contains(this.home);
        Assertions.assertThat(this.punish(CompositeVictim.of(STEVE, ip("203.0.113.99")))
                .issuedAddress().flatMap(KnownAddress::address)).as("composite")
                .contains(this.home);
    }

    @Test
    void playerNeverSeenAndAddressVictimsHaveNone() throws Exception {
        this.connect(STEVE, this.home);

        Assertions.assertThat(this.punish(PlayerVictim.of(ALEX)).issuedAddress()).isEmpty();
        Assertions.assertThat(this.punish(AddressVictim.of(this.home)).issuedAddress()).isEmpty();
        Assertions.assertThat(this.punish(AddressRangeVictim.of(ip("203.0.113.0"), 24))
                .issuedAddress()).isEmpty();
    }

    @Test
    void redactedIssuedAddressKeepsItsHash() {
        this.connect(STEVE, this.home);
        final Punishment ban = this.punish(PlayerVictim.of(STEVE));
        this.read(dsl -> dsl.update(SakuraTables.ADDRESSES)
                .setNull(SakuraTables.ADDRESSES.ADDRESS).execute());

        Assertions.assertThat(this.reload(ban).issuedAddress()).hasValueSatisfying(issued -> {
            Assertions.assertThat(issued.redacted()).isTrue();
            Assertions.assertThat(issued.hash()).isEqualTo(this.hasher.hex(this.home));
        });
        this.run(this.console, "sb info " + ban.id());
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("Address when punished: erased address");
    }

    @Test
    void infoShowsTheAddressCensoredUnlessTheViewerMaySeeAddresses() {
        this.known(STEVE, "Steve");
        this.connect(STEVE, this.home);
        final Punishment ban = this.punish(PlayerVictim.of(STEVE));
        final FakeCommandActor censored = FakeCommandActor.player(VIEWER, "Viewer",
                Permissions.INFO);
        final FakeCommandActor allowed = FakeCommandActor.player(VIEWER, "Viewer",
                Permissions.INFO, Permissions.VIEW_IPS);

        this.run(censored, "sb info " + ban.id());
        this.run(allowed, "sb info " + ban.id());
        this.run(this.console, "sb info " + ban.id());

        final String full = this.home.getHostAddress();
        Assertions.assertThat(String.join("\n", censored.texts()))
                .contains("Address when punished: " + censoredHome())
                .doesNotContain(full);
        Assertions.assertThat(String.join("\n", allowed.texts()))
                .contains("Address when punished: " + full);
        Assertions.assertThat(String.join("\n", this.console.texts()))
                .contains("Address when punished: " + full);
    }

    @Test
    void infoLeavesTheLineOutWithoutAnAddress() {
        final Punishment ban = this.punish(PlayerVictim.of(ALEX));

        this.run(this.console, "sb info " + ban.id());

        Assertions.assertThat(String.join("\n", this.console.texts()))
                .doesNotContain("Address when punished");
    }

    private String censoredHome() {
        final byte[] bytes = this.home.getAddress();
        return Byte.toUnsignedInt(bytes[0]) + "." + Byte.toUnsignedInt(bytes[1]) + ".*.*";
    }
}
