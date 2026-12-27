package net.serlith.sakurabans.core.enforce;

import net.serlith.sakurabans.api.model.PlayerVictim;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.punish.DraftPunishment;
import net.serlith.sakurabans.api.punish.PunishOptions;
import net.serlith.sakurabans.core.ServiceTest;
import net.serlith.sakurabans.core.fake.FakeOnlinePlayer;
import net.serlith.sakurabans.core.message.MessageKey;
import net.serlith.sakurabans.core.model.LoginAttempt;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

/** {@code enforcement.network-kick} on a backend asks for a network-wide disconnect. */
class NetworkKickTest extends ServiceTest {

    @Override
    protected String configYaml() {
        return "enforcement:\n  network-kick: true\n";
    }

    private void punish(final PunishmentType type) {
        this.service.punish(DraftPunishment.builder(type, PlayerVictim.of(STEVE), MODERATOR)
                .build(), PunishOptions.defaults()).join();
    }

    @Test
    void bansDisconnectFromTheNetwork() {
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.punish(PunishmentType.BAN);

        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(steve.networkKicked()).isTrue();
        Assertions.assertThat(plain(steve.disconnectReason().orElseThrow()))
                .matches(this.saying(MessageKey.SCREEN_BAN, "remaining",
                        this.rendered(MessageKey.TIME_PERMANENT)));
    }

    @Test
    void banFoundAtTheJoinDisconnectsFromTheNetworkToo() {
        this.loginGate.check(new LoginAttempt(STEVE, "Steve", this.home, null)).join();
        this.punish(PunishmentType.BAN);
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.loginGate.joined(STEVE);

        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(steve.networkKicked()).isTrue();
    }

    @Test
    void kicksStayLocal() {
        final FakeOnlinePlayer steve = this.platform.join(STEVE, "Steve", this.home);

        this.punish(PunishmentType.KICK);

        eventually(() -> steve.disconnectReason().isPresent());
        Assertions.assertThat(steve.networkKicked()).isFalse();
    }
}
