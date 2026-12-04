package net.serlith.sakurabans.core.enforce;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.model.LoginAttempt;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

/**
 * STRICT: a player ban reaches the other accounts on the player's addresses. They get the
 * address screen, which doesn't say whose ban it is; only the banned account gets its own.
 */
class StrictBanScreenTest extends ServiceTest {

    @Override
    protected String configYaml() {
        return "notifications:\n  public: []\nenforcement:\n  address-strictness: STRICT\n";
    }

    private LoginDecision login(final UUID uuid, final String name) {
        return this.loginGate.check(new LoginAttempt(uuid, name, this.home, null)).join();
    }

    private void ban(final @Nullable Duration duration) {
        this.service.punish(DraftPunishment.builder(PunishmentType.BAN, PlayerVictim.of(STEVE),
                        MODERATOR).reason("cheating").duration(duration).build(),
                PunishOptions.defaults()).join();
    }

    @Test
    void anotherAccountOnTheAddressGetsTheAddressScreenAtLogin() {
        this.login(STEVE, "Steve");
        this.ban(null);

        Assertions.assertThat(this.login(ALEX, "Alex"))
                .isInstanceOfSatisfying(LoginDecision.Denied.class, denied ->
                        Assertions.assertThat(plain(denied.screen()))
                                .contains("Reason: cheating", "Expiration: permanent")
                                .doesNotContain("Username", "Steve"));
        Assertions.assertThat(this.login(STEVE, "Steve"))
                .isInstanceOfSatisfying(LoginDecision.Denied.class, denied ->
                        Assertions.assertThat(plain(denied.screen()))
                                .contains("Username: Steve", "Reason: cheating"));
    }

    @Test
    void anotherAccountOnlineOnTheAddressIsKickedWithTheAddressScreen() {
        this.login(STEVE, "Steve");
        this.login(ALEX, "Alex");
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);
        final FakeOnlinePlayer alex = this.platform.join(ALEX, "Alex", this.home);

        this.ban(Duration.ofDays(1));

        eventually(() -> steve.disconnectReason().isPresent()
                && alex.disconnectReason().isPresent());
        Assertions.assertThat(plain(steve.disconnectReason().orElseThrow()))
                .contains("Username: Steve", "Expiration: 1 day");
        Assertions.assertThat(plain(alex.disconnectReason().orElseThrow()))
                .contains("Reason: cheating", "Expiration: 1 day")
                .doesNotContain("Username", "Steve");
    }
}
