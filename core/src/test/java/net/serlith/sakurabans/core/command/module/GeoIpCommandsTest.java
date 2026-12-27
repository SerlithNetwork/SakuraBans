package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.command.FakeCommandActor;
import net.serlith.sakurabans.core.geoip.Country;
import net.serlith.sakurabans.core.geoip.CountryLookup;
import net.serlith.sakurabans.core.geoip.GeoIpService;
import net.serlith.sakurabans.core.geoip.GeoIpTestFiles;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.permission.Permissions;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.Optional;
import java.util.UUID;

/** {@code /geoip <target>} with MaxMind's test database. */
class GeoIpCommandsTest extends CommandTest {

    private static final InetAddress BRITISH = GeoIpTestFiles.address("81.2.69.142");
    private static final UUID HELPER = UUID.fromString("6a1f2c4e-0d3b-4f7a-9e21-3c5b7d9f1a2b");

    private GeoIpService geoip;
    private FakeCommandActor helper;

    @Override
    protected String configYaml() {
        return "geoip:\n  enabled: true\ndisplay:\n  censor-ip-addresses: true\n";
    }

    @BeforeEach
    void openGeoIp() {
        this.geoip = GeoIpTestFiles.ready(this.dir, this.config, this.executors, this.clock,
                this.log.logger());
        this.countries = this.geoip;
        this.players.recordConnection(STEVE, "Steve", this.now.get(), BRITISH, null).join();
        this.players.recordConnection(ALEX, "Alex", this.now.get(), null, null).join();
        this.helper = FakeCommandActor.player(HELPER, "Helper", Permissions.GEOIP);
    }

    @AfterEach
    void stopGeoIp() {
        this.geoip.stop();
    }

    private String result(final String target, final String country, final String code) {
        return this.rendered(MessageKey.GEOIP_RESULT, "target", target, "country", country,
                "code", code);
    }

    private String reply(final FakeCommandActor actor, final String line) {
        actor.clear();
        this.run(actor, line);
        return actor.last();
    }

    @Test
    void playersCountriesComeFromTheirLastAddress() {
        Assertions.assertThat(this.reply(this.console, "geoip Steve"))
                .isEqualTo(this.result("Steve (81.2.69.142)", "United Kingdom", "GB"));
        Assertions.assertThat(this.reply(this.console, "geoip " + STEVE))
                .isEqualTo(this.result("Steve (81.2.69.142)", "United Kingdom", "GB"));
    }

    @Test
    void censoredAddressesAreShownInFullOnlyWithViewIps() {
        Assertions.assertThat(this.reply(this.helper, "geoip Steve"))
                .isEqualTo(this.result("Steve (81.*.*.*)", "United Kingdom", "GB"));
        Assertions.assertThat(this.reply(this.helper, "geoip 89.160.20.112"))
                .isEqualTo(this.result("89.*.*.*", "Sweden", "SE"));

        this.helper.grant(Permissions.VIEW_IPS);

        Assertions.assertThat(this.reply(this.helper, "geoip Steve"))
                .isEqualTo(this.result("Steve (81.2.69.142)", "United Kingdom", "GB"));
        Assertions.assertThat(this.reply(this.helper, "geoip 89.160.20.112"))
                .isEqualTo(this.result("89.160.20.112", "Sweden", "SE"));
    }

    @Test
    void anAddressWithoutCountryIsUnknown() {
        Assertions.assertThat(this.reply(this.console, "geoip 203.0.113.7"))
                .isEqualTo(this.rendered(MessageKey.GEOIP_UNKNOWN, "target", "203.0.113.7"));
        Assertions.assertThat(this.reply(this.console, "geoip 192.168.1.10"))
                .isEqualTo(this.rendered(MessageKey.GEOIP_UNKNOWN, "target", "192.168.1.10"));
    }

    @Test
    void unknownPlayersAndPlayersWithoutAddress() {
        Assertions.assertThat(this.reply(this.console, "geoip Nobody"))
                .isEqualTo(this.rendered(MessageKey.COMMAND_UNKNOWN_TARGET, "input", "Nobody"));
        Assertions.assertThat(this.reply(this.console, "geoip Alex"))
                .isEqualTo(this.rendered(MessageKey.COMMAND_NO_ADDRESS, "name", "Alex"));
        Assertions.assertThat(this.reply(this.console, "geoip #12"))
                .isEqualTo(this.rendered(MessageKey.COMMAND_ID_NOT_ALLOWED));
        Assertions.assertThat(this.reply(this.console, "geoip 81.2.69.0/24"))
                .isEqualTo(this.rendered(MessageKey.GEOIP_TARGET));
    }

    @Test
    void theCommandNeedsItsPermission() {
        final FakeCommandActor nobody = FakeCommandActor.player(UUID.randomUUID(), "Nobody");

        Assertions.assertThat(this.reply(nobody, "geoip Steve"))
                .doesNotContain("United Kingdom")
                .matches(this.holding(MessageKey.COMMAND_CAPTION_EXCEPTION_NO_PERMISSION));
    }

    @Test
    void offAndWithoutDatabaseTheReplySaysSo() {
        this.countries = CountryLookup.disabled();
        Assertions.assertThat(this.reply(this.console, "geoip Steve"))
                .isEqualTo(this.rendered(MessageKey.GEOIP_DISABLED));

        this.countries = new CountryLookup() {
            @Override
            public Optional<Country> country(final InetAddress address) {
                return Optional.empty();
            }

            @Override
            public State state() {
                return State.NO_DATABASE;
            }
        };
        Assertions.assertThat(this.reply(this.console, "geoip Steve"))
                .isEqualTo(this.rendered(MessageKey.GEOIP_NO_DATABASE));
    }
}
